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
import com.aureus.moneytracking.storage.LedgerRepositoryFactory
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import com.aureus.moneytracking.domain.CalendarDates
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

internal fun renewalReminders(data: LedgerSnapshot, now: Instant, zone: ZoneId): List<PlannedReminder> {
    val assigned = data.notifications.flatMap { it.subscriptionIds }.toSet()
    return data.subscriptions.mapNotNull { sub ->
        if (sub.paused || sub.id in assigned) return@mapNotNull null
        val first = sub.nextPaymentDate
        val cycle = sub.cycleDays.toLong()
        // Delivery refills the queue even when the ledger has not been opened since the last renewal.
        val delta = ChronoUnit.DAYS.between(first, now.atZone(zone).toLocalDate().plusDays(2))
        var due = CalendarDates.plus(first, maxOf(0L, delta / cycle) * cycle) ?: return@mapNotNull null
        if (due == sub.startDate || renewalAt(due, zone) <= now) {
            due = CalendarDates.plus(due, cycle) ?: return@mapNotNull null
        }
        if (sub.manual && due != first) return@mapNotNull null
        val at = renewalAt(due, zone)
        val message = if (sub.manual) "Perpanjang ${sub.name} dalam 2 hari." else "${sub.name} akan diperpanjang 2 hari lagi."
        PlannedReminder(100_000_000 + Math.floorMod(sub.id.hashCode(), 1_900_000_000), at,
            "Pengingat langganan", message, RENEWAL, sub.id)
    }
}

internal fun LedgerSnapshot.hasActivity(day: LocalDate) = day in checkIns || transactions.any {
    it.type != TransactionType.TRANSFER && it.recordedOn == day
}

// A daily check-in is independent of the subscription switch and its alarm queue.
internal object DailyReminder {
    const val KEY = "daily"
    private const val ID = 20400

    fun sync(context: Context, ready: LedgerState.Ready, now: Instant, zone: ZoneId) {
        val alarms = requireNotNull(context.getSystemService(AlarmManager::class.java))
        val manager = requireNotNull(context.getSystemService(NotificationManager::class.java))
        val today = now.atZone(zone).toLocalDate()
        val enabled = ready.snapshot.dailyReminder && AndroidReminderScheduler.canNotify(context)
        val done = ready.snapshot.hasActivity(today)
        val prefs = context.getSharedPreferences("daily", Context.MODE_PRIVATE)
        val key = "${ready.generation}:$today"
        val due = today.atTime(20, 0).atZone(zone)
        val next = if (done || prefs.getString("posted", null) == key || prefs.getString("dismissed", null) == key) due.plusDays(1) else due
        val intent = Intent(context, ReminderReceiver::class.java).setAction(ReminderCoordinator.ACTION)
            .putExtra(ReminderCoordinator.KEY, KEY).putExtra(ReminderCoordinator.TOKEN, "${ready.generation}:${next.toLocalDate()}")
        val operation = PendingIntent.getBroadcast(context, ID, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        if (!enabled || done || now < due.toInstant()) manager.cancel(KEY, ID)
        if (!enabled) alarms.cancel(operation)
        else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.toInstant().toEpochMilli(), operation)
    }

    @SuppressLint("MissingPermission")
    suspend fun deliver(context: Context, token: String?) {
        val ready = ReminderCoordinator.readyLedger(context) ?: return
        val now = Instant.now()
        val zone = ZoneId.systemDefault()
        val local = now.atZone(zone)
        val day = local.toLocalDate()
        val key = "${ready.generation}:$day"
        val prefs = context.getSharedPreferences("daily", Context.MODE_PRIVATE)
        if (token == key && local.hour >= 20 && ready.snapshot.dailyReminder && !ready.snapshot.hasActivity(day) &&
            AndroidReminderScheduler.canNotify(context) && prefs.getString("posted", null) != key && prefs.getString("dismissed", null) != key) {
            ReminderCoordinator.channel(context)
            val notification = NotificationCompat.Builder(context, ReminderCoordinator.CHANNEL)
                .setSmallIcon(R.drawable.ic_launcher_foreground).setContentTitle("Waktunya mencatat")
                .setContentText("Catat transaksi hari ini atau tandai hari tanpa transaksi.")
                .setAutoCancel(true).setContentIntent(ReminderCoordinator.launchIntent(context, ID)).build()
            if (LedgerRepositoryFactory.create(context).state.value === ready) {
                requireNotNull(context.getSystemService(NotificationManager::class.java)).notify(KEY, ID, notification)
                prefs.edit().putString("posted", key).apply()
            }
        }
        val current = LedgerRepositoryFactory.create(context).state.value as? LedgerState.Ready ?: return
        sync(context, current, now, zone)
    }
}
