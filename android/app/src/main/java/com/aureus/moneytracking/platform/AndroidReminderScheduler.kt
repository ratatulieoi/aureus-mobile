package com.aureus.moneytracking.platform

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import com.aureus.moneytracking.R
import com.aureus.moneytracking.contract.LedgerSnapshot
import com.aureus.moneytracking.contract.LedgerState
import com.aureus.moneytracking.contract.ReminderScheduler
import com.aureus.moneytracking.domain.NotificationPlanner
import com.aureus.moneytracking.platform.legacy.LegacyNotificationCleanup
import com.aureus.moneytracking.storage.LedgerRepositoryFactory
import java.io.IOException
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray

class AndroidReminderScheduler(context: Context) : ReminderScheduler {
    private val context = context.applicationContext

    companion object {
        fun canNotify(context: Context): Boolean {
            if (Build.VERSION.SDK_INT >= 33 &&
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) return false
            val manager = requireNotNull(context.getSystemService(NotificationManager::class.java))
            return manager.areNotificationsEnabled() && (Build.VERSION.SDK_INT < 26 ||
                manager.getNotificationChannel(ReminderCoordinator.CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE)
        }
    }

    override suspend fun sync(snapshot: LedgerSnapshot, now: Instant, zone: ZoneId) {
        withContext(Dispatchers.IO) {
            ReminderCoordinator.mutex.withLock {
                // The UI may have queued this call before a restore. Always use the committed state.
                ReminderCoordinator.syncLocked(context, now, zone)
                val store = ReminderStateFile(context)
                val state = store.read()
                val failedInProcess = ReminderCoordinator.backgroundFailure.getAndSet(false)
                if (state.backgroundFailure || failedInProcess) {
                    if (state.backgroundFailure) store.write(state.copy(backgroundFailure = false))
                    throw IOException("Pengingat latar belakang sebelumnya gagal diproses. Jadwal sudah dicoba ulang; pengiriman yang terlewat tidak dapat dipastikan.")
                }
            }
        }
    }
}

internal object ReminderCoordinator {
    val mutex = Mutex()
    val backgroundFailure = AtomicBoolean()
    val legacyBroadcastIds: MutableSet<Int> = ConcurrentHashMap.newKeySet()
    const val CHANNEL = "aureus-reminders"
    const val ACTION = "com.aureus.moneytracking.REMINDER"
    const val KEY = "aureus.reminder.key"
    const val TOKEN = "aureus.reminder.token"

    suspend fun syncLocked(context: Context, now: Instant, zone: ZoneId) {
        val repository = LedgerRepositoryFactory.create(context)
        val store = ReminderStateFile(context)
        val alarms = requireNotNull(context.getSystemService(AlarmManager::class.java))
        while (true) {
            currentCoroutineContext().ensureActive()
            val ready = repository.state.value as? LedgerState.Ready
                ?: throw IOException("Buka Aureus dan selesaikan pemulihan sebelum menjadwalkan pengingat.")
            val snapshot = ready.snapshot
            val previous = store.read()
            val state = previous.forGeneration(ready.generation)
            DailyReminder.sync(context, ready, now, zone)
            val enabled = snapshot.notificationPreferences.enabled
            val allowed = enabled && AndroidReminderScheduler.canNotify(context)
            val planned = if (enabled) {
                val imported = if (state.nativeHandoff) emptyList() else
                    LegacyNotificationCleanup.pendingLocked(context, snapshot, now, zone, state)
                // Reconciliation advances nextPaymentDate before today's alarm fires.
                val carried = (state.pending + imported).filter {
                    (allowed || it.reminder.at > now) && isCurrent(it, snapshot, zone)
                }
                val future = (NotificationPlanner.plan(snapshot, now, zone) + renewalReminders(snapshot, now, zone)).map { reminder ->
                    PendingReminder(reminder, checkNotNull(signature(snapshot, reminder.notificationId, reminder.subscriptionId, zone)))
                }
                state.select(carried + future)
            } else emptyList()

            if (repository.state.value !== ready) continue
            for (entry in previous.pending) {
                currentCoroutineContext().ensureActive()
                if (!allowed || planned.none { it.key == entry.key && it.reminder.id == entry.reminder.id }) {
                    pendingIntent(context, entry, null, PendingIntent.FLAG_NO_CREATE)?.let { operation ->
                        alarms.cancel(operation)
                        operation.cancel()
                    }
                }
            }
            currentCoroutineContext().ensureActive()
            if (repository.state.value !== ready) continue
            // Verify the new queue on disk before touching even one still-live Capacitor alarm.
            val prepared = state.copy(nativeHandoff = true, pending = planned)
            if (prepared != previous) store.write(prepared)
            currentCoroutineContext().ensureActive()
            if (repository.state.value !== ready) continue
            LegacyNotificationCleanup.cancelLocked(context, ready)
            if (repository.state.value !== ready) continue
            legacyBroadcastIds.clear()
            if (!allowed || planned.isEmpty()) return
            channel(context)
            for (entry in planned) {
                currentCoroutineContext().ensureActive()
                if (repository.state.value !== ready) break
                val operation = pendingIntent(context, entry, ready.generation, PendingIntent.FLAG_UPDATE_CURRENT)!!
                // Inexact by design. Doze and vendor power policies can delay delivery.
                alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, entry.reminder.at.toEpochMilli(), operation)
            }
            if (repository.state.value === ready) return
        }
    }

    @SuppressLint("MissingPermission") // canNotify checks POST_NOTIFICATIONS without requesting it.
    suspend fun deliverLocked(context: Context, key: String, token: String?) {
        val ready = readyLedger(context) ?: return
        val store = ReminderStateFile(context)
        val state = store.read()
        val zone = ZoneId.systemDefault()
        val entry = state.pending.firstOrNull { it.key == key }
        if (entry != null && state.authorizes(entry, token, ready, Instant.now(), zone) && AndroidReminderScheduler.canNotify(context)) {
            channel(context)
            val reminder = entry.reminder
            val notification = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle(reminder.title)
                .setContentText(reminder.message)
                .setStyle(NotificationCompat.BigTextStyle().bigText(reminder.message))
                .setAutoCancel(true)
                .setContentIntent(launchIntent(context, reminder.id))
                .build()
            val manager = requireNotNull(context.getSystemService(NotificationManager::class.java))
            currentCoroutineContext().ensureActive()
            if (LedgerRepositoryFactory.create(context).state.value === ready) {
                manager.notify(key, reminder.id, notification)
                // Posting and this write cannot be atomic. A crash here can repeat delivery.
                store.write(state.copy(
                    pending = state.pending - entry,
                    delivered = (state.delivered + key).toList().takeLast(128).toSet(),
                ))
            }
        }
        syncLocked(context, Instant.now(), ZoneId.systemDefault())
    }

    fun signature(snapshot: LedgerSnapshot, notificationId: String, subscriptionId: String, zone: ZoneId): String? {
        val subscription = snapshot.subscriptions.firstOrNull { it.id == subscriptionId && !it.paused } ?: return null
        if (notificationId == RENEWAL && snapshot.notifications.none { subscriptionId in it.subscriptionIds }) {
            return renewalSignature(subscription, zone)
        }
        val rule = snapshot.notifications.firstOrNull { it.id == notificationId && subscriptionId in it.subscriptionIds } ?: return null
        return buildJsonArray {
            add(rule.title); add(rule.message); add(rule.daysBefore); add(rule.time)
            add(subscription.name); add(subscription.amount); add(subscription.startDate.toString()); add(subscription.cycleDays)
            add(zone.id)
        }.toString()
    }

    fun isCurrent(entry: PendingReminder, snapshot: LedgerSnapshot, zone: ZoneId): Boolean {
        if (!snapshot.notificationPreferences.enabled || signature(snapshot, entry.reminder.notificationId, entry.reminder.subscriptionId, zone) != entry.signature) return false
        val subscription = snapshot.subscriptions.first { it.id == entry.reminder.subscriptionId }
        if (entry.reminder.notificationId == RENEWAL && snapshot.notifications.none { subscription.id in it.subscriptionIds }) {
            return matchesRenewal(subscription, entry.reminder.at, zone)
        }
        val rule = snapshot.notifications.firstOrNull { it.id == entry.reminder.notificationId } ?: return false
        val at = entry.reminder.at.atZone(zone)
        val due = at.toLocalDate().plusDays(rule.daysBefore.toLong())
        val expected = at.toLocalDate().atTime(LocalTime.parse(rule.time)).atZone(zone).toInstant()
        return entry.reminder.at == expected && due >= subscription.startDate && (!subscription.manual || due == subscription.nextPaymentDate) &&
            Math.floorMod(ChronoUnit.DAYS.between(due, subscription.nextPaymentDate), subscription.cycleDays.toLong()) == 0L
    }

    suspend fun readyLedger(context: Context): LedgerState.Ready? {
        val repository = LedgerRepositoryFactory.create(context)
        (repository.state.value as? LedgerState.Ready)?.let { return it }
        // Never queue behind foreground WebView capture when no native ledger exists.
        if (!LegacyNotificationCleanup.hasNativeFile(context)) return null
        repository.initialize(allowLegacyMigration = false)
        return repository.state.value as? LedgerState.Ready
    }

    fun channel(context: Context) {
        if (Build.VERSION.SDK_INT >= 26) {
            requireNotNull(context.getSystemService(NotificationManager::class.java)).createNotificationChannel(
                NotificationChannel(CHANNEL, "Pengingat Aureus", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "Pengingat mencatat dan jatuh tempo langganan"
                    enableVibration(true)
                    lockscreenVisibility = android.app.Notification.VISIBILITY_PRIVATE
                },
            )
        }
    }

    fun launchIntent(context: Context, id: Int): PendingIntent? =
        context.packageManager.getLaunchIntentForPackage(context.packageName)?.let { intent ->
            PendingIntent.getActivity(context, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }

    private fun pendingIntent(context: Context, entry: PendingReminder, generation: String?, flags: Int): PendingIntent? =
        PendingIntent.getBroadcast(context, entry.reminder.id,
            Intent(context, ReminderReceiver::class.java).apply {
                action = ACTION
                data = Uri.Builder().scheme("aureus").authority("reminder").appendPath(entry.key).build()
                putExtra(KEY, entry.key)
                if (generation != null) putExtra(TOKEN, entry.token(generation))
            }, flags or PendingIntent.FLAG_IMMUTABLE)
}
