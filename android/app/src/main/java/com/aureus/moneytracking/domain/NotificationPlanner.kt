package com.aureus.moneytracking.domain

import com.aureus.moneytracking.contract.AppNotification
import com.aureus.moneytracking.contract.LedgerSnapshot
import com.aureus.moneytracking.contract.PlannedReminder
import com.aureus.moneytracking.contract.Subscription
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

object NotificationPlanner {
    private const val MAX_PENDING = 64
    private const val MIN_ID = 100_000_000
    private const val MAX_ID = 1_999_999_999
    private const val ID_RANGE = MAX_ID - MIN_ID + 1L

    private data class Occurrence(val at: Instant, val subscription: Subscription)

    fun plan(snapshot: LedgerSnapshot, now: Instant, zone: ZoneId): List<PlannedReminder> {
        if (!snapshot.notificationPreferences.enabled) return emptyList()
        validateLedger(snapshot)
        val rules = snapshot.notifications.filter { it.subscriptionIds.isNotEmpty() }
        if (rules.isEmpty()) return emptyList()
        val limit = maxOf(1, MAX_PENDING / rules.size)
        val used = mutableSetOf<Int>()
        val amounts = NumberFormat.getIntegerInstance(INDONESIAN)
        val reminders = rules.flatMap { rule ->
            val due = if (rule.daysBefore == 0) "hari ini" else "${rule.daysBefore} hari lagi"
            occurrences(rule, snapshot.subscriptions, now, zone, limit).mapIndexed { index, occurrence ->
                val subscription = occurrence.subscription
                val amount = amounts.format(subscription.amount)
                fun render(text: String) = text.replace("{name}", subscription.name)
                    .replace("{amount}", amount).replace("{due}", due)

                var id = nativeId("${rule.id}:${subscription.id}:$index")
                while (!used.add(id)) id = if (id == MAX_ID) MIN_ID else id + 1
                PlannedReminder(id, occurrence.at, render(rule.title), render(rule.message), rule.id, subscription.id)
            }
        }
        return immutable(reminders.sortedBy { it.at }.take(MAX_PENDING))
    }

    private fun occurrences(
        rule: AppNotification,
        subscriptions: List<Subscription>,
        now: Instant,
        zone: ZoneId,
        limit: Int,
    ): List<Occurrence> {
        val time = LocalTime.parse(rule.time)
        val assigned = rule.subscriptionIds.toHashSet()
        val occurrences = mutableListOf<Occurrence>()
        // Ties follow ledger order, not the order in which the user assigned the rule.
        for (subscription in subscriptions) {
            if (subscription.id !in assigned || subscription.paused) continue
            var due = subscription.nextPaymentDate
            var count = 0
            // v2.5.6 probes two extra cycles for reminder times that have already passed.
            for (iteration in 0 until limit + 2) {
                val day = CalendarDates.plus(due, -rule.daysBefore.toLong())
                val at = day?.atTime(time)?.atZone(zone)?.toInstant()
                if (at != null && at > now) {
                    occurrences += Occurrence(at, subscription)
                    if (++count == limit) break
                }
                if (subscription.manual) break
                due = CalendarDates.plus(due, subscription.cycleDays.toLong()) ?: break
            }
        }
        return occurrences.sortedBy { it.at }.take(limit)
    }

    // Keep the WebView's unsigned 32-bit FNV-1a mapping for pending Android identities.
    private fun nativeId(source: String): Int {
        var hash = 0x811c9dc5.toInt()
        for (character in source) hash = (hash xor character.code) * 16_777_619
        return (MIN_ID + (hash.toLong() and 0xffffffffL) % ID_RANGE).toInt()
    }
}
