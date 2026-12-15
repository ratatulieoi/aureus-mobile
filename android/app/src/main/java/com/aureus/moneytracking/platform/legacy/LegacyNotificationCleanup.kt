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
import com.aureus.moneytracking.platform.AndroidReminderScheduler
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
            val ready = ReminderCoordinator.readyLedger(context.applicationContext)
                ?: return@withContext LegacyCleanupResult.Failed("Buka Aureus dan selesaikan migrasi sebelum mengambil alih pengingat lama.")
            AndroidReminderScheduler(context).sync(ready.snapshot, Instant.now(), ZoneId.systemDefault())
            LegacyCleanupResult.Complete
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            LegacyCleanupResult.Failed("Pengingat lama belum berhasil dibatalkan. Buka Aureus untuk mencoba lagi.")
        }
    }

    // The preference file is shared by the old plugin. A numeric request code alone is not ownership.
    private fun owned(key: String, raw: Any?): JSONObject? {
        val id = key.toIntOrNull() ?: return null
        if (id !in 100_000_000..1_999_999_999 || id.toString() != key) return null
        val source = JSONObject(raw as? String ?: throw IOException("Penyimpanan pengingat lama tidak dapat dibaca."))
        if (source.optInt("id") != id || source.optString("channelId") != ReminderCoordinator.CHANNEL) return null
        val extra = source.optJSONObject("extra") ?: return null
        if (extra.optString("aureusNotificationId").isBlank() || extra.optString("subscriptionId").isBlank()) return null
        return source
    }

    private fun saved(context: Context, id: Int): JSONObject? {
        val key = id.toString()
        val raw = context.getSharedPreferences(STORE, Context.MODE_PRIVATE).all[key] ?: return null
        return owned(key, raw)
    }

    internal suspend fun pendingLocked(context: Context, snapshot: LedgerSnapshot, now: Instant, zone: ZoneId, state: ReminderState): List<PendingReminder> {
        if (!snapshot.notificationPreferences.enabled) return emptyList()
        val result = mutableListOf<PendingReminder>()
        for ((key, raw) in context.getSharedPreferences(STORE, Context.MODE_PRIVATE).all) {
            currentCoroutineContext().ensureActive()
            val source = owned(key, raw) ?: continue
            if (source.optBoolean("cancelled", false)) continue
            val id = key.toInt()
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

    internal suspend fun cancelLocked(context: Context, ready: LedgerState.Ready) {
        val journal = ReminderStateFile(context).read()
        check(journal.nativeHandoff && journal.generation == ready.generation) { "Antrean pengingat harus tersimpan sebelum pembatalan lama." }
        val repository = LedgerRepositoryFactory.create(context)
        val alarms = requireNotNull(context.getSystemService(AlarmManager::class.java))
        var failure: Exception? = null
        for ((key, raw) in context.getSharedPreferences(STORE, Context.MODE_PRIVATE).all) {
            currentCoroutineContext().ensureActive()
            if (repository.state.value !== ready) return
            try {
                if (owned(key, raw) == null) continue
                val id = key.toInt()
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
        val id = intent.getIntExtra(ID, Int.MIN_VALUE)
        val source = saved(context, id) ?: return
        val ready = ReminderCoordinator.readyLedger(context)
        val store = ReminderStateFile(context)
        val state = store.read()
        if (ready != null) {
            // Only the first handoff may import fired IDs. A late old broadcast cannot revive a restored rule.
            ReminderCoordinator.syncLocked(context, Instant.now(), ZoneId.systemDefault())
            return
        }
        if (state.nativeHandoff || hasNativeFile(context)) return
        if (source.optBoolean("cancelled", false) || !AndroidReminderScheduler.canNotify(context)) return
        ReminderCoordinator.channel(context)
        val occurrence = occurrence(id, source)
        if (occurrence != null && (occurrence.reminder.at > Instant.now() || occurrence.key in state.legacyDelivered || occurrence.key in state.delivered)) return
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
        if (repository.state.value is LedgerState.Ready) {
            ReminderCoordinator.syncLocked(context, Instant.now(), ZoneId.systemDefault())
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
        val entry = occurrence(id, saved(context, id) ?: return) ?: return
        val store = ReminderStateFile(context)
        val state = store.read()
        // Old notification IDs are reused between cycles. A previous dismissal cannot cancel a future occurrence.
        if (state.nativeHandoff || entry.reminder.at > Instant.now()) return
        // A dismissal is delivery evidence. Retain the old source rather than deleting it.
        store.write(state.copy(legacyDelivered = (state.legacyDelivered + entry.key).toList().takeLast(128).toSet()))
    }

    internal suspend fun restoreLocked(context: Context) {
        if (!unlocked(context)) return
        if (ReminderCoordinator.readyLedger(context) != null) {
            ReminderCoordinator.syncLocked(context, Instant.now(), ZoneId.systemDefault())
            return
        }
        val stateFile = ReminderStateFile(context)
        val state = stateFile.read()
        if (state.nativeHandoff || hasNativeFile(context) || !AndroidReminderScheduler.canNotify(context)) return
        ReminderCoordinator.channel(context)
        val now = System.currentTimeMillis()
        var unresolvedPast = false
        for ((key, raw) in context.getSharedPreferences(STORE, Context.MODE_PRIVATE).all.toSortedMap()) {
            currentCoroutineContext().ensureActive()
            if (hasNativeFile(context)) return
            val source = owned(key, raw) ?: continue
            if (source.optBoolean("cancelled", false)) continue
            val id = key.toInt()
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
        val directory = File(context.noBackupFilesDir, "aureus")
        return listOf("ledger.json", "ledger.json.bak", "ledger.json.new", "ledger-established").any { File(directory, it).exists() }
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
