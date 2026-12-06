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
import java.time.ZoneId
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray

class AndroidReminderScheduler(context: Context) : ReminderScheduler {
    private val context = context.applicationContext

    override suspend fun sync(snapshot: LedgerSnapshot, now: Instant, zone: ZoneId) {
        withContext(Dispatchers.IO) {
            val repository = LedgerRepositoryFactory.create(context)
            repository.initialize(allowLegacyMigration = false)
            ReminderCoordinator.mutex.withLock {
                val current = (repository.state.value as? LedgerState.Ready)?.snapshot
                    ?: throw IOException("Buka Aureus dan selesaikan pemulihan sebelum menjadwalkan pengingat.")
                // A queued UI snapshot can predate a restore. Only the repository's current state is authoritative.
                ReminderCoordinator.syncLocked(context, current, now, zone)
                val store = ReminderStateFile(context)
                val state = store.read()
                val failedInProcess = ReminderCoordinator.backgroundFailure.getAndSet(false)
                if (state.backgroundFailure || failedInProcess) {
                    store.write(state.copy(backgroundFailure = false))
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

    suspend fun prepareLocked(context: Context, snapshot: LedgerSnapshot, now: Instant, zone: ZoneId, legacyFired: PendingReminder? = null): ReminderState {
        currentCoroutineContext().ensureActive()
        val store = ReminderStateFile(context)
        val state = store.read()
        val previous = state.pending
        val planned = if (snapshot.notificationPreferences.enabled && canNotify(context)) {
            val imported = if (state.nativeHandoff) emptyList() else
                LegacyNotificationCleanup.pendingLocked(context, snapshot, now, zone, state)
            // Checkpoints advance on reconciliation, not on delivery. Keep valid future occurrences too.
            val carried = (listOfNotNull(legacyFired) + previous + imported).filter { isCurrent(it, snapshot, zone) }
            val future = NotificationPlanner.plan(snapshot, now, zone).map { reminder ->
                PendingReminder(reminder, signature(snapshot, reminder.notificationId, reminder.subscriptionId, zone)!!)
            }
            (carried + future).distinctBy { it.key }
                .filter { it.key !in state.delivered && it.key !in state.legacyDelivered }
                .sortedWith(compareBy<PendingReminder> { it.reminder.at }.thenBy { it.key }).take(64)
        } else emptyList()

        // Retain the old native registry until obsolete native identities have been cancelled.
        for (entry in previous) {
            currentCoroutineContext().ensureActive()
            if (planned.none { it.key == entry.key && it.reminder.id == entry.reminder.id }) cancel(context, entry)
        }
        currentCoroutineContext().ensureActive()
        val latest = (LedgerRepositoryFactory.create(context).state.value as? LedgerState.Ready)?.snapshot
            ?: throw IOException("Ledger belum siap untuk mengambil alih pengingat.")
        if (latest != snapshot) return prepareLocked(context, latest, now, zone)
        // Restore forces enabled=false. Still complete handoff with an empty queue, never reimport old IDs.
        val prepared = state.copy(nativeHandoff = true, pending = planned)
        // Persist future legacy occurrences before cancelling their still-live old alarms.
        store.write(prepared)
        currentCoroutineContext().ensureActive()
        LegacyNotificationCleanup.cancelLocked(context)
        legacyBroadcastIds.clear()
        return prepared
    }

    suspend fun syncLocked(context: Context, snapshot: LedgerSnapshot, now: Instant, zone: ZoneId, legacyFired: PendingReminder? = null) {
        val planned = prepareLocked(context, snapshot, now, zone, legacyFired).pending
        if (planned.isEmpty()) return
        channel(context)
        val alarms = requireNotNull(context.getSystemService(AlarmManager::class.java))
        for (entry in planned) {
            currentCoroutineContext().ensureActive()
            val operation = pendingIntent(context, entry, PendingIntent.FLAG_UPDATE_CURRENT)!!
            // Inexact by design. Doze and vendor power policies can delay delivery.
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, entry.reminder.at.toEpochMilli(), operation)
        }
    }

    @SuppressLint("MissingPermission") // canNotify checks POST_NOTIFICATIONS without requesting it.
    suspend fun deliverLocked(context: Context, key: String) {
        val repository = LedgerRepositoryFactory.create(context)
        val snapshot = readySnapshot(context) ?: return
        val store = ReminderStateFile(context)
        val state = prepareLocked(context, snapshot, Instant.now(), ZoneId.systemDefault())
        val entry = state.pending.firstOrNull { it.key == key }
        if (entry == null) {
            syncLocked(context, snapshot, Instant.now(), ZoneId.systemDefault())
            return
        }
        val now = Instant.now()
        if (entry.reminder.at.isAfter(now)) {
            syncLocked(context, snapshot, now, ZoneId.systemDefault())
            return
        }
        if (!snapshot.notificationPreferences.enabled || !canNotify(context) || !isCurrent(entry, snapshot)) {
            syncLocked(context, snapshot, now, ZoneId.systemDefault())
            return
        }
        if (key !in state.delivered && key !in state.legacyDelivered) {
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
            val latest = (repository.state.value as? LedgerState.Ready)?.snapshot ?: return
            if (!latest.notificationPreferences.enabled || !isCurrent(entry, latest)) {
                syncLocked(context, latest, Instant.now(), ZoneId.systemDefault())
                return
            }
            currentCoroutineContext().ensureActive()
            requireNotNull(context.getSystemService(NotificationManager::class.java)).notify(key, reminder.id, notification)
            // Posting and this write cannot be atomic. A crash here can repeat delivery.
            store.write(state.copy(
                pending = state.pending.filterNot { it.key == key },
                delivered = (state.delivered + key).toList().takeLast(128).toSet(),
            ))
        }
        syncLocked(context, snapshot, now, ZoneId.systemDefault())
    }

    fun signature(snapshot: LedgerSnapshot, notificationId: String, subscriptionId: String, zone: ZoneId = ZoneId.systemDefault()): String? {
        val rule = snapshot.notifications.firstOrNull { it.id == notificationId && subscriptionId in it.subscriptionIds } ?: return null
        val subscription = snapshot.subscriptions.firstOrNull { it.id == subscriptionId } ?: return null
        return JSONArray(listOf(rule.title, rule.message, rule.daysBefore, rule.time,
            subscription.name, subscription.amount, subscription.startDate.toString(), subscription.cycleDays, zone.id)).toString()
    }

    internal fun isCurrent(entry: PendingReminder, snapshot: LedgerSnapshot, zone: ZoneId = ZoneId.systemDefault()): Boolean {
        if (!snapshot.notificationPreferences.enabled || signature(snapshot, entry.reminder.notificationId, entry.reminder.subscriptionId, zone) != entry.signature) return false
        val rule = snapshot.notifications.first { it.id == entry.reminder.notificationId }
        val subscription = snapshot.subscriptions.first { it.id == entry.reminder.subscriptionId }
        val at = entry.reminder.at.atZone(zone)
        val due = at.toLocalDate().plusDays(rule.daysBefore.toLong())
        val expected = at.toLocalDate().atTime(LocalTime.parse(rule.time)).atZone(zone).toInstant()
        return entry.reminder.at == expected && due >= subscription.startDate &&
            Math.floorMod(ChronoUnit.DAYS.between(due, subscription.nextPaymentDate), subscription.cycleDays.toLong()) == 0L
    }

    internal suspend fun readySnapshot(context: Context): LedgerSnapshot? {
        val repository = LedgerRepositoryFactory.create(context)
        (repository.state.value as? LedgerState.Ready)?.let { return it.snapshot }
        // Never queue behind foreground WebView capture when no native ledger exists.
        if (!LegacyNotificationCleanup.hasNativeFile(context)) return null
        repository.initialize(allowLegacyMigration = false)
        return (repository.state.value as? LedgerState.Ready)?.snapshot
    }

    fun canNotify(context: Context): Boolean =
        (Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
            requireNotNull(context.getSystemService(NotificationManager::class.java)).areNotificationsEnabled()

    fun channel(context: Context) {
        if (Build.VERSION.SDK_INT >= 26) {
            requireNotNull(context.getSystemService(NotificationManager::class.java)).createNotificationChannel(
                NotificationChannel(CHANNEL, "Pengingat Aureus", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "Pengingat jatuh tempo langganan Aureus"
                    enableVibration(true)
                    lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
                },
            )
        }
    }

    fun launchIntent(context: Context, id: Int): PendingIntent? =
        context.packageManager.getLaunchIntentForPackage(context.packageName)?.let { intent ->
            PendingIntent.getActivity(context, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }

    private fun pendingIntent(context: Context, entry: PendingReminder, flags: Int): PendingIntent? =
        PendingIntent.getBroadcast(context, entry.reminder.id,
            Intent(context, ReminderReceiver::class.java).apply {
                action = ACTION
                data = Uri.Builder().scheme("aureus").authority("reminder").appendPath(entry.key).build()
                putExtra(KEY, entry.key)
            }, flags or PendingIntent.FLAG_IMMUTABLE)

    private fun cancel(context: Context, entry: PendingReminder) {
        pendingIntent(context, entry, PendingIntent.FLAG_NO_CREATE)?.let { operation ->
            requireNotNull(context.getSystemService(AlarmManager::class.java)).cancel(operation)
            operation.cancel()
        }
    }
}
