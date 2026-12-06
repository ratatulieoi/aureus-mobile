package com.aureus.moneytracking.domain

import com.aureus.moneytracking.contract.*
import java.time.Instant
import java.time.ZoneId

internal data class RenewalResult(val snapshot: LedgerSnapshot, val blocked: List<String>)

internal object SubscriptionEngine {
    // renewal_ + ID + _YYYY-MM-DD consumes 19 characters, leaving 109 of the 128-character ID limit.
    fun reconcile(snapshot: LedgerSnapshot, now: Instant, zone: ZoneId): RenewalResult {
        val today = now.atZone(zone).toLocalDate()
        val blocked = mutableListOf<String>()
        val additions = mutableListOf<Transaction>()
        val ids = snapshot.transactions.mapTo(mutableSetOf()) { it.id }
        val subscriptions = snapshot.subscriptions.map { subscription ->
            var due = subscription.nextPaymentDate
            var occurrences = 0
            val planned = mutableListOf<Transaction>()
            while (due <= today && occurrences < 1_000) {
                val next = CalendarDates.plus(due, subscription.cycleDays.toLong()) ?: break
                val at = try { validateInstant(due.atTime(12, 0).atZone(zone).toInstant()) }
                catch (_: BackupValidationException) { break }
                if (subscription.amount > 0) planned += Transaction(
                    "renewal_${subscription.id}_$due", TransactionType.EXPENSE, subscription.amount,
                    "Langganan", "Perpanjangan: ${subscription.name}", at,
                )
                occurrences++
                due = next
            }
            if (due <= today) {
                blocked += subscription.id
                subscription
            } else {
                additions += planned.filter { ids.add(it.id) }
                subscription.copy(nextPaymentDate = due)
            }
        }
        return RenewalResult(snapshot.copy(transactions = additions + snapshot.transactions, subscriptions = subscriptions).frozen(), immutable(blocked))
    }
}
