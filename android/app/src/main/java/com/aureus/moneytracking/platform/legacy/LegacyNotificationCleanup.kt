package com.aureus.moneytracking.platform.legacy

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.UserManager
import com.aureus.moneytracking.R
import com.aureus.moneytracking.contract.LedgerSnapshot
import com.aureus.moneytracking.contract.LedgerState
import com.aureus.moneytracking.contract.LegacyCleanupResult
import com.aureus.moneytracking.contract.PlannedReminder
import com.aureus.moneytracking.platform.PendingReminder
import com.aureus.moneytracking.platform.ReminderCoordinator
import com.aureus.moneytracking.platform.ReminderState
import com.aureus.moneytracking.platform.ReminderStateFile
import com.aureus.moneytracking.storage.LedgerRepositoryFactory
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.text.NumberFormat
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

object LegacyNotificationCleanup {
    private const val STORE = "NOTIFICATION_STORE"
    private const val COMPONENT = "com.capacitorjs.plugins.localnotifications.TimedNotificationPublisher"
    private const val NOTIFICATION = "NotificationPublisher.notification"
    private const val ID = "LocalNotificationId"
    private const val CRON = "NotificationPublisher.cron"

    suspend fun cancelLegacySchedules(context: Context): LegacyCleanupResult = withContext(Dispatchers.IO) {
        try {
            val repository = LedgerRepositoryFactory.create(context.applicationContext)
            repository.initialize(allowLegacyMigration = false)
            ReminderCoordinator.mutex.withLock {
                val snapshot = (repository.state.value as? LedgerState.Ready)?.snapshot
                    ?: return@withLock LegacyCleanupResult.Failed("Buka Aureus dan selesaikan migrasi sebelum mengambil alih pengingat lama.")
                ReminderCoordinator.prepareLocked(context.applicationContext, snapshot, Instant.now(), ZoneId.systemDefault())
                LegacyCleanupResult.Complete
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            LegacyCleanupResult.Failed("Pengingat lama belum berhasil dibatalkan. Buka Aureus untuk mencoba lagi.")
        }
    }

    internal suspend fun pendingLocked(context: Context, snapshot: LedgerSnapshot, now: Instant, zone: ZoneId, state: ReminderState): List<PendingReminder> {
        if (!snapshot.notificationPreferences.enabled) return emptyList()
        val result = mutableListOf<PendingReminder>()
        for ((key, raw) in context.getSharedPreferences(STORE, Context.MODE_PRIVATE).all) {
            currentCoroutineContext().ensureActive()
            val id = key.toIntOrNull() ?: throw IOException("Identitas pengingat lama tidak dapat dibaca.")
            val source = JSONObject(raw as? String ?: throw IOException("Penyimpanan pengingat lama tidak dapat dibaca."))
            if (source.optBoolean("cancelled", false)) continue
            val entry = occurrence(id, source) ?: continue
            // Future one-shots are pending. Past dates need an actual received broadcast, never a time guess.
            if (!entry.reminder.at.isAfter(now) && id !in ReminderCoordinator.legacyBroadcastIds) continue
            if (entry.key in state.legacyDelivered || entry.key in state.delivered) continue
            val valid = validated(entry, snapshot, zone) ?: continue
            result.add(valid)
            result.sortWith(compareBy<PendingReminder> { it.reminder.at }.thenBy { it.key })
            if (result.size > 64) result.removeAt(result.lastIndex)
        }
        return result
    }

    private fun validated(entry: PendingReminder, snapshot: LedgerSnapshot, zone: ZoneId): PendingReminder? {
        val signature = ReminderCoordinator.signature(snapshot, entry.reminder.notificationId, entry.reminder.subscriptionId, zone) ?: return null
        val rule = snapshot.notifications.first { it.id == entry.reminder.notificationId }
        val subscription = snapshot.subscriptions.first { it.id == entry.reminder.subscriptionId }
        fun text(template: String): String = template.replace("{name}", subscription.name)
            .replace("{amount}", NumberFormat.getIntegerInstance(Locale.forLanguageTag("id-ID")).format(subscription.amount))
            .replace("{due}", if (rule.daysBefore == 0) "hari ini" else "${rule.daysBefore} hari lagi")
        if (entry.reminder.title != text(rule.title) || entry.reminder.message != text(rule.message)) return null
        return entry.copy(signature = signature).takeIf { ReminderCoordinator.isCurrent(it, snapshot, zone) }
    }

    internal suspend fun cancelLocked(context: Context) {
        check(ReminderStateFile(context).read().nativeHandoff) { "Antrean pengingat harus tersimpan sebelum pembatalan lama." }
        val alarms = requireNotNull(context.getSystemService(AlarmManager::class.java))
        var failure: Exception? = null
        for ((key, _) in context.getSharedPreferences(STORE, Context.MODE_PRIVATE).all) {
            currentCoroutineContext().ensureActive()
            try {
                val id = key.toIntOrNull() ?: throw IOException("Identitas pengingat lama tidak dapat dibaca.")
                if (id.toString() != key) throw IOException("Identitas pengingat lama tidak kanonis.")
                // Identity has null action, data, MIME and categories. Extras do not participate.
                oldPendingIntent(context, id, PendingIntent.FLAG_NO_CREATE)?.let { operation ->
                    alarms.cancel(operation)
                    operation.cancel()
                }
            } catch (problem: Exception) {
                if (failure == null) failure = problem
            }
        }
        failure?.let { throw it }
        // Keep NOTIFICATION_STORE and every ACTION_TYPE_STORE<id> unchanged as recovery evidence.
    }

    @SuppressLint("MissingPermission") // canNotify checks POST_NOTIFICATIONS without requesting it.
    internal suspend fun receiveLocked(context: Context, intent: Intent) {
        intent.setExtrasClassLoader(Notification::class.java.classLoader)
        if (!unlocked(context)) return
        val repository = LedgerRepositoryFactory.create(context)
        val snapshot = ReminderCoordinator.readySnapshot(context)
        val id = intent.getIntExtra(ID, Int.MIN_VALUE)
        if (id == Int.MIN_VALUE && !intent.hasExtra(ID)) return
        val raw = context.getSharedPreferences(STORE, Context.MODE_PRIVATE).all[id.toString()] as? String
        val source = raw?.let { JSONObject(it) } ?: return
        val store = ReminderStateFile(context)
        val state = store.read()
        if (snapshot == null && (state.nativeHandoff || hasNativeFile(context))) return
        val occurrence = if (source.optBoolean("cancelled", false)) null else occurrence(id, source)
        if (snapshot != null) {
            // This broadcast proves an old alarm fired, unlike comparing schedule.at to now.
            val fired = occurrence?.let { validated(it, snapshot, ZoneId.systemDefault()) }
            ReminderCoordinator.syncLocked(context, snapshot, Instant.now(), ZoneId.systemDefault(), fired)
            return
        }
        if (source.optBoolean("cancelled", false) || !ReminderCoordinator.canNotify(context)) return
        if (occurrence != null && occurrence.key in state.legacyDelivered) return
        val notification = if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(NOTIFICATION, Notification::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra<Notification>(NOTIFICATION)
        } ?: throw IOException("Pengingat lama tidak memuat notifikasi Android.")
        val rebuilt = Notification.Builder.recoverBuilder(context, notification)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentIntent(ReminderCoordinator.launchIntent(context, id))
            .setWhen(System.currentTimeMillis())
            .build()
        currentCoroutineContext().ensureActive()
        val latest = (repository.state.value as? LedgerState.Ready)?.snapshot
        if (latest != null) {
            ReminderCoordinator.syncLocked(context, latest, Instant.now(), ZoneId.systemDefault(), occurrence?.let { validated(it, latest, ZoneId.systemDefault()) })
            return
        }
        if (hasNativeFile(context)) return
        requireNotNull(context.getSystemService(NotificationManager::class.java)).notify(id, rebuilt)
        if (occurrence != null) {
            // NotificationManager and the journal cannot commit atomically.
            store.write(state.copy(legacyDelivered = (state.legacyDelivered + occurrence.key).toList().takeLast(128).toSet()))
        }
        val cron = intent.getStringExtra(CRON)
        if (cron != null) {
            currentCoroutineContext().ensureActive()
            val next = LegacyCron.next(cron, System.currentTimeMillis())
            val operation = oldPendingIntent(context, id, PendingIntent.FLAG_UPDATE_CURRENT, intent)!!
            requireNotNull(context.getSystemService(AlarmManager::class.java)).set(AlarmManager.RTC_WAKEUP, next, operation)
        }
    }

    internal fun dismissLocked(context: Context, intent: Intent) {
        if (!intent.hasExtra(ID)) return
        val id = intent.getIntExtra(ID, Int.MIN_VALUE)
        val raw = context.getSharedPreferences(STORE, Context.MODE_PRIVATE).all[id.toString()] as? String ?: return
        val entry = occurrence(id, JSONObject(raw)) ?: return
        val store = ReminderStateFile(context)
        val state = store.read()
        // A dismissal is delivery evidence. Retain the old source rather than deleting it.
        store.write(state.copy(legacyDelivered = (state.legacyDelivered + entry.key).toList().takeLast(128).toSet()))
    }

    internal suspend fun restoreLocked(context: Context) {
        if (!unlocked(context)) return
        val snapshot = ReminderCoordinator.readySnapshot(context)
        if (snapshot != null) {
            ReminderCoordinator.syncLocked(context, snapshot, Instant.now(), ZoneId.systemDefault())
            return
        }
        val stateFile = ReminderStateFile(context)
        val state = stateFile.read()
        if (state.nativeHandoff || hasNativeFile(context) || !ReminderCoordinator.canNotify(context)) return
        ReminderCoordinator.channel(context)
        val now = System.currentTimeMillis()
        var unresolvedPast = false
        for ((key, raw) in context.getSharedPreferences(STORE, Context.MODE_PRIVATE).all.toSortedMap()) {
            currentCoroutineContext().ensureActive()
            if (hasNativeFile(context)) return
            val id = key.toIntOrNull() ?: throw IOException("Identitas pengingat lama tidak dapat dibaca.")
            val source = JSONObject(raw as? String ?: throw IOException("Penyimpanan pengingat lama tidak dapat dibaca."))
            if (source.optBoolean("cancelled", false)) continue
            val schedule = source.optJSONObject("schedule") ?: continue
            val occurrence = occurrence(id, source)
            if (occurrence != null && occurrence.key in state.legacyDelivered) continue
            // A package update preserves registered alarms. Do not replace their parcelled notification.
            if (oldPendingIntent(context, id, PendingIntent.FLAG_NO_CREATE) != null) continue
            val at = schedule.optString("at").takeIf { it.isNotBlank() }?.let { Instant.parse(it).toEpochMilli() }
            val every = schedule.optString("every").takeIf { it.isNotBlank() }
            val on = schedule.optJSONObject("on")
            if (at == null && every == null && on == null) continue
            // A past one-shot in the old store may have fired already. Never infer delivery from its date.
            if (at != null && at <= now && !schedule.optBoolean("repeats", false)) {
                unresolvedPast = true
                continue
            }
            val notification = LegacyNotifications.build(context, id, source)
            val intent = oldIntent(context).apply {
                putExtra(ID, id)
                putExtra(NOTIFICATION, notification)
            }
            val alarms = requireNotNull(context.getSystemService(AlarmManager::class.java))
            currentCoroutineContext().ensureActive()
            when {
                at != null -> {
                    if (schedule.optBoolean("repeats", false)) {
                        if (at <= now) continue
                        val operation = oldPendingIntent(context, id, PendingIntent.FLAG_UPDATE_CURRENT, intent)!!
                        alarms.setRepeating(AlarmManager.RTC_WAKEUP, at, at - now, operation)
                    } else {
                        val operation = oldPendingIntent(context, id, PendingIntent.FLAG_UPDATE_CURRENT, intent)!!
                        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, operation)
                    }
                }
                every != null -> {
                    val interval = LegacyCron.interval(every, schedule.optInt("count", 1))
                    val operation = oldPendingIntent(context, id, PendingIntent.FLAG_UPDATE_CURRENT, intent)!!
                    alarms.setRepeating(AlarmManager.RTC_WAKEUP, Math.addExact(now, interval), interval, operation)
                }
                on != null -> {
                    val cron = LegacyCron.fromJson(on)
                    intent.putExtra(CRON, cron)
                    val operation = oldPendingIntent(context, id, PendingIntent.FLAG_UPDATE_CURRENT, intent)!!
                    alarms.set(AlarmManager.RTC_WAKEUP, LegacyCron.next(cron, now), operation)
                }
            }
        }
        if (unresolvedPast) stateFile.write(state.copy(backgroundFailure = true))
    }

    internal fun unlocked(context: Context): Boolean = context.getSystemService(UserManager::class.java)?.isUserUnlocked == true

    internal fun hasNativeFile(context: Context): Boolean {
        val base = File(context.noBackupFilesDir, "aureus/ledger.json")
        return base.exists() || File(base.path + ".bak").exists() || File(base.path + ".new").exists()
    }

    private fun oldIntent(context: Context): Intent = Intent().setClassName(context.packageName, COMPONENT)

    private fun oldPendingIntent(context: Context, id: Int, flags: Int, intent: Intent = oldIntent(context)): PendingIntent? =
        PendingIntent.getBroadcast(context, id, intent, flags or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)

    private fun occurrence(id: Int, source: JSONObject): PendingReminder? {
        val schedule = source.optJSONObject("schedule") ?: return null
        if (schedule.optBoolean("repeats", false) || !schedule.isNull("every") || !schedule.isNull("on")) return null
        if (id !in 100_000_000..1_999_999_999) return null
        val at = schedule.optString("at").takeIf { it.isNotBlank() }?.let { Instant.parse(it) } ?: return null
        val extra = source.optJSONObject("extra") ?: return null
        val notificationId = extra.optString("aureusNotificationId").takeIf { it.isNotBlank() } ?: return null
        val subscriptionId = extra.optString("subscriptionId").takeIf { it.isNotBlank() } ?: return null
        return PendingReminder(PlannedReminder(id, at, source.optString("title"), source.optString("body"), notificationId, subscriptionId), "")
    }
}
