package com.aureus.moneytracking.platform

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.aureus.moneytracking.R
import com.aureus.moneytracking.contract.*
import com.aureus.moneytracking.domain.CalendarDates
import com.aureus.moneytracking.storage.LedgerRepositoryFactory
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray

internal const val RENEWAL = "aureus:renewal:2"

private fun renewalAt(due: LocalDate, zone: ZoneId) = due.minusDays(2).atTime(9, 0).atZone(zone).toInstant()

internal fun matchesRenewal(sub: Subscription, at: Instant, zone: ZoneId): Boolean {
    val due = at.atZone(zone).toLocalDate().plusDays(2)
    val days = ChronoUnit.DAYS.between(sub.nextPaymentDate, due)
    return due > sub.startDate && days >= 0 && (days == 0L || !sub.manual && days % sub.cycleDays == 0L) &&
        at == renewalAt(due, zone)
}

internal fun renewalSignature(sub: Subscription, zone: ZoneId) = buildJsonArray {
    add(sub.name); add(sub.manual); add(sub.cycleDays); add(sub.nextPaymentDate.toString()); add(sub.startDate.toString()); add(zone.id)
}.toString()

internal fun renewalReminders(data: LedgerSnapshot, now: Instant, zone: ZoneId): List<PendingReminder> {
    val horizon = now.atZone(zone).toLocalDate().plusDays(2)
    return data.subscriptions.mapNotNull { sub ->
        if (sub.paused) return@mapNotNull null
        val first = sub.nextPaymentDate
        val cycle = sub.cycleDays.toLong()
        // Delivery refills the queue even when the ledger has not been opened since the last renewal.
        val delta = ChronoUnit.DAYS.between(first, horizon)
        var due = CalendarDates.plus(first, maxOf(0L, delta / cycle) * cycle) ?: return@mapNotNull null
        if (due == sub.startDate || renewalAt(due, zone) <= now) {
            due = CalendarDates.plus(due, cycle) ?: return@mapNotNull null
        }
        if (sub.manual && due != first) return@mapNotNull null
        val at = renewalAt(due, zone)
        val message = if (sub.manual) "Perpanjang ${sub.name} dalam 2 hari." else "${sub.name} akan diperpanjang 2 hari lagi."
        val reminder = PlannedReminder(100_000_000 + Math.floorMod(sub.id.hashCode(), 1_900_000_000), at,
            "Pengingat langganan", message, RENEWAL, sub.id)
        PendingReminder(reminder, renewalSignature(sub, zone))
    }
}

internal fun LedgerSnapshot.hasActivity(day: LocalDate) = day in checkIns || transactions.any {
    it.type != TransactionType.TRANSFER && it.recordedOn == day
}

// A daily check-in is independent of the subscription switch and its alarm queue.
internal object DailyReminder {
    const val KEY = "daily"
    private const val ID = 20400

    suspend fun deliver(context: Context, token: String?) {
        if (token == null) return
        var ready = ReminderCoordinator.readyLedger(context) ?: return
        val repository = LedgerRepositoryFactory.create(context)
        // A display-only edit can replace Ready without scheduling another sync.
        // Keep the original alarm token so a restore cannot authorize a stale delivery.
        while (true) {
            currentCoroutineContext().ensureActive()
            sync(context, ready, token)
            val current = repository.state.value as? LedgerState.Ready ?: return
            if (current === ready) return
            ready = current
        }
    }

    @SuppressLint("MissingPermission") // canNotify checks POST_NOTIFICATIONS.
    suspend fun sync(context: Context, ready: LedgerState.Ready, alarmToken: String? = null) {
        val alarms = requireNotNull(context.getSystemService(AlarmManager::class.java))
        val manager = requireNotNull(context.getSystemService(NotificationManager::class.java))
        val intent = Intent(context, ReminderReceiver::class.java).setAction(ReminderCoordinator.ACTION)
        val enabled = ready.snapshot.dailyReminder
        if (enabled) ReminderCoordinator.channel(context)
        val allowed = enabled && AndroidReminderScheduler.canNotify(context)
        currentCoroutineContext().ensureActive()
        if (LedgerRepositoryFactory.create(context).state.value !== ready) return
        if (!allowed) {
            manager.cancel(KEY, ID)
            PendingIntent.getBroadcast(context, ID, intent, PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)
                ?.let { alarms.cancel(it) }
            return
        }

        // Read the wall clock under the alarm mutex, not before foreground reconciliation.
        val zone = ZoneId.systemDefault()
        val now = Instant.now()
        val today = now.atZone(zone).toLocalDate()
        val key = "${ready.generation}:$today"
        val prefs = context.getSharedPreferences(KEY, Context.MODE_PRIVATE)
        val done = ready.snapshot.hasActivity(today)
        val due = today.atTime(20, 0).atZone(zone).toInstant()
        val pending = !done && prefs.getString("posted", null) != key
        // A normal sync can catch up today directly. A stale broadcast can only re-arm the current slot.
        val post = pending && now >= due && (alarmToken == null || alarmToken == key)
        val next = if (pending && !post) today else today.plusDays(1)
        intent.putExtra(ReminderCoordinator.KEY, KEY).putExtra(ReminderCoordinator.TOKEN, "${ready.generation}:$next")
        currentCoroutineContext().ensureActive()
        if (LedgerRepositoryFactory.create(context).state.value !== ready) return
        val operation = PendingIntent.getBroadcast(context, ID, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        // Re-arm before posting: a failed notification must not break the one-shot alarm chain.
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.atTime(20, 0).atZone(zone).toInstant().toEpochMilli(), operation)
        if (done || now < due) manager.cancel(KEY, ID)
        if (!post) return

        val notification = NotificationCompat.Builder(context, ReminderCoordinator.CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_foreground).setContentTitle("Waktunya mencatat")
            .setContentText("Catat transaksi hari ini atau tandai hari tanpa transaksi.")
            .setAutoCancel(true).setContentIntent(ReminderCoordinator.launchIntent(context, ID)).build()
        currentCoroutineContext().ensureActive()
        if (!AndroidReminderScheduler.canNotify(context) || LedgerRepositoryFactory.create(context).state.value !== ready) return
        manager.notify(KEY, ID, notification)
        // Finish the write before goAsync() releases the background process.
        if (!prefs.edit().putString("posted", key).commit()) throw IOException("Status pengingat harian tidak tersimpan.")
    }
}
