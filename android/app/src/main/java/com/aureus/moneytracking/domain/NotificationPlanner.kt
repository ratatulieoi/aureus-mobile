package com.aureus.moneytracking.domain

import com.aureus.moneytracking.contract.*
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

object NotificationPlanner {
    private const val MIN_ID = 100_000_000
    private const val MAX_ID = 1_999_999_999
    private const val ID_RANGE = 1_900_000_000L
    private data class Occurrence(val at: Instant, val subscription: Subscription)

    fun plan(snapshot: LedgerSnapshot, now: Instant, zone: ZoneId): List<PlannedReminder> {
        if (!snapshot.notificationPreferences.enabled) return emptyList()
        val assigned = snapshot.notifications.filter { it.subscriptionIds.isNotEmpty() }
        val limit = maxOf(1, 64 / maxOf(1, assigned.size))
        val used = mutableSetOf<Int>()
        val result = assigned.flatMap { notification ->
            val occurrences = mutableListOf<Occurrence>()
            snapshot.subscriptions.filter { it.id in notification.subscriptionIds }.forEach { subscription ->
                var due = subscription.nextPaymentDate
                var count = 0
                for (iteration in 0 until limit + 2) {
                    if (count >= limit) break
                    val day = CalendarDates.plus(due, -notification.daysBefore.toLong())
                    val at = day?.atTime(LocalTime.parse(notification.time))?.atZone(zone)?.toInstant()
                    if (at != null && at > now) {
                        occurrences += Occurrence(at, subscription)
                        count++
                    }
                    due = CalendarDates.plus(due, subscription.cycleDays.toLong()) ?: break
                }
            }
            occurrences.sortedBy { it.at }.take(limit).mapIndexed { index, occurrence ->
                var id = nativeId("${notification.id}:${occurrence.subscription.id}:$index")
                while (!used.add(id)) id = if (id == MAX_ID) MIN_ID else id + 1
                PlannedReminder(id, occurrence.at, template(notification.title, notification, occurrence.subscription),
                    template(notification.message, notification, occurrence.subscription), notification.id, occurrence.subscription.id)
            }
        }.sortedBy { it.at }.take(64)
        return immutable(result)
    }

    private fun nativeId(source: String): Int {
        var hash = 0x811c9dc5.toInt()
        source.forEach { hash = (hash xor it.code) * 16777619 }
        return (MIN_ID + ((hash.toLong() and 0xffffffffL) % ID_RANGE)).toInt()
    }
    private fun template(text: String, notification: AppNotification, subscription: Subscription): String = text
        .replace("{name}", subscription.name)
        .replace("{amount}", NumberFormat.getIntegerInstance(INDONESIAN).format(subscription.amount))
        .replace("{due}", if (notification.daysBefore == 0) "hari ini" else "${notification.daysBefore} hari lagi")
}
