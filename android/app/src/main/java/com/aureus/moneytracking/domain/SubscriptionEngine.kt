package com.aureus.moneytracking.domain

import com.aureus.moneytracking.contract.*
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

internal fun LedgerSnapshot.prependTransaction(row: Transaction) = copy(
    transactions = listOf(row) + transactions,
    checkIns = row.recordedOn?.let { checkIns - it } ?: checkIns,
)

internal data class RenewalResult(val snapshot: LedgerSnapshot, val blocked: List<String>)

internal object SubscriptionEngine {
    private const val MAX_RENEWALS = 1_000
    private val colors = listOf(
        "bg-red-200 text-red-800", "bg-blue-200 text-blue-800", "bg-green-200 text-green-800",
        "bg-yellow-200 text-yellow-800", "bg-purple-200 text-purple-800", "bg-pink-200 text-pink-800",
    )

    fun add(
        snapshot: LedgerSnapshot,
        draft: SubscriptionDraft,
        id: String,
        transactionId: String? = null,
        now: Instant,
        zone: ZoneId,
    ): LedgerSnapshot {
        val local = now.truncatedTo(ChronoUnit.MILLIS).atZone(zone)
        val today = local.toLocalDate()
        val future = draft.startDate > today
        val next = CalendarDates.plus(draft.startDate, draft.cycleDays.toLong())
            ?: invalid("nextPaymentDate", "Tanggal jatuh tempo tidak valid")
        val subscription = Subscription(
            id, draft.name.jsTrim(), draft.amount, draft.startDate, draft.cycleDays, if (future) draft.startDate else next,
            colors[snapshot.subscriptions.size % colors.size], draft.accountId, manual = draft.manual, icon = draft.icon,
        )
        val added = snapshot.copy(subscriptions = snapshot.subscriptions + subscription)
        if (future || !draft.createTransactionNow || draft.amount == 0L) return added.checked()
        val at = paymentTime(draft.startDate, local.toLocalTime(), zone)
        val first = subscription.payment(draft.startDate, at, today, transactionId)
        return added.prependTransaction(first).checked()
    }

    private fun Subscription.payment(
        due: LocalDate, at: Instant, recordedOn: LocalDate? = null, transactionId: String? = null,
    ): Transaction {
        val label = if (due == startDate) "Langganan Baru" else "Perpanjangan"
        return Transaction(
            transactionId ?: "renewal_${id}_$due", TransactionType.EXPENSE, amount, "Langganan", "$label: $name", at, accountId,
            recordedOn = recordedOn, subscriptionId = id,
        )
    }

    fun renew(snapshot: LedgerSnapshot, id: String, now: Instant, zone: ZoneId): LedgerSnapshot {
        val index = snapshot.subscriptionIndex(id)
        val sub = snapshot.subscriptions[index]
        if (!sub.manual || sub.paused) invalid("id", "Langganan tidak dapat diperpanjang secara manual")
        val today = now.atZone(zone).toLocalDate()
        val due = sub.nextPaymentDate
        val next = CalendarDates.plus(maxOf(today, due), sub.cycleDays.toLong())
            ?: invalid("nextPaymentDate", "Tanggal jatuh tempo tidak valid")
        val subscriptions = snapshot.subscriptions.toMutableList()
        subscriptions[index] = sub.copy(nextPaymentDate = next)
        val renewed = snapshot.copy(subscriptions = subscriptions)
        val payment = sub.payment(due, now.truncatedTo(ChronoUnit.MILLIS), today)
        if (sub.amount == 0L || snapshot.transactions.any { it.id == payment.id }) return renewed.checked()
        return renewed.prependTransaction(payment).checked()
    }

    fun update(snapshot: LedgerSnapshot, subscription: Subscription, today: LocalDate = LocalDate.now()): LedgerSnapshot {
        val index = snapshot.subscriptionIndex(subscription.id)
        val subscriptions = snapshot.subscriptions.toMutableList()
        var updated = subscription.copy(name = subscription.name.jsTrim())
        val due = updated.nextPaymentDate
        if (subscriptions[index].paused && !updated.paused && !updated.manual && due <= today) {
            // Resume on the original cycle without charging for the paused interval.
            if (updated.cycleDays !in 1..36_600 || due < updated.startDate || due.year !in 1..9999) {
                invalid("nextPaymentDate", "Jadwal langganan tidak valid")
            }
            val skip = (ChronoUnit.DAYS.between(due, today) / updated.cycleDays + 1) * updated.cycleDays
            val next = CalendarDates.plus(due, skip) ?: invalid("nextPaymentDate", "Tanggal jatuh tempo tidak valid")
            updated = updated.copy(nextPaymentDate = next)
        }
        subscriptions[index] = updated
        return snapshot.copy(subscriptions = subscriptions).checked()
    }

    fun delete(snapshot: LedgerSnapshot, id: String): LedgerSnapshot {
        val index = snapshot.subscriptionIndex(id)
        val subscriptions = snapshot.subscriptions.toMutableList().apply { removeAt(index) }
        val notifications = snapshot.notifications.map { it.copy(subscriptionIds = it.subscriptionIds - id) }
        return snapshot.copy(subscriptions = subscriptions, notifications = notifications).checked()
    }

    fun reorder(snapshot: LedgerSnapshot, activeId: String, overId: String): LedgerSnapshot {
        val from = snapshot.subscriptionIndex(activeId)
        val to = snapshot.subscriptionIndex(overId)
        val subscriptions = snapshot.subscriptions.toMutableList()
        subscriptions.add(to, subscriptions.removeAt(from))
        return snapshot.copy(subscriptions = subscriptions).checked()
    }

    private fun LedgerSnapshot.subscriptionIndex(id: String): Int = subscriptions.indexOfFirst { it.id == id }.also {
        if (it < 0) invalid("id", "Langganan tidak ditemukan")
    }

    fun addNotification(snapshot: LedgerSnapshot, id: String, draft: NotificationDraft): LedgerSnapshot {
        val rule = snapshot.notification(id, draft, original = null)
        return snapshot.copy(notifications = snapshot.notifications + rule).checked()
    }

    fun updateNotification(snapshot: LedgerSnapshot, id: String, draft: NotificationDraft): LedgerSnapshot {
        val index = snapshot.notificationIndex(id)
        val notifications = snapshot.notifications.toMutableList()
        notifications[index] = snapshot.notification(id, draft, notifications[index])
        return snapshot.copy(notifications = notifications).checked()
    }

    fun deleteNotification(snapshot: LedgerSnapshot, id: String): LedgerSnapshot {
        val index = snapshot.notificationIndex(id)
        val notifications = snapshot.notifications.toMutableList().apply { removeAt(index) }
        return snapshot.copy(notifications = notifications).checked()
    }

    private fun LedgerSnapshot.notificationIndex(id: String): Int = notifications.indexOfFirst { it.id == id }.also {
        if (it < 0) invalid("id", "Notifikasi tidak ditemukan")
    }

    private fun LedgerSnapshot.notification(id: String, draft: NotificationDraft, original: AppNotification?): AppNotification {
        val rule = AppNotification(id, draft.title.jsTrim(), draft.message.jsTrim(), draft.daysBefore, draft.time, draft.subscriptionIds)
        fun sameContent(other: AppNotification) = other.title == rule.title && other.message == rule.message &&
            other.daysBefore == rule.daysBefore && other.time == rule.time

        // Assignment-only edits must still work for identical rules retained from a backup.
        if ((original == null || !sameContent(original)) && notifications.any(::sameContent)) {
            invalid("notifications", "Notifikasi ini sudah ada")
        }
        return rule
    }

    private fun LedgerSnapshot.checked(): LedgerSnapshot = frozen().also { validateLedger(it) }

    private fun paymentTime(day: LocalDate, time: LocalTime, zone: ZoneId): Instant {
        val at = day.atTime(time).atZone(zone)
        if (at.toLocalDate() != day) invalid("date", "Tanggal tidak tersedia di zona waktu ini")
        return validateInstant(at.toInstant())
    }

    fun reconcile(snapshot: LedgerSnapshot, now: Instant, zone: ZoneId): RenewalResult {
        validateLedger(snapshot)
        val today = now.atZone(zone).toLocalDate()
        val blocked = mutableListOf<String>()
        val additions = mutableListOf<Transaction>()
        val ids = snapshot.transactions.mapTo(mutableSetOf()) { it.id }
        val subscriptions = snapshot.subscriptions.map { subscription ->
            var due = subscription.nextPaymentDate
            if (subscription.paused || subscription.manual || due > today) return@map subscription
            val planned = mutableListOf<Transaction>()
            var occurrences = 0
            while (due <= today && occurrences < MAX_RENEWALS) {
                val next = CalendarDates.plus(due, subscription.cycleDays.toLong()) ?: break
                val at = try {
                    paymentTime(due, LocalTime.NOON, zone)
                } catch (_: BackupValidationException) {
                    break
                }
                if (subscription.amount > 0) {
                    planned += subscription.payment(due, at)
                }
                occurrences++
                due = next
            }
            // Do not publish partial charges or advance a checkpoint that is still overdue.
            if (due <= today) {
                blocked += subscription.id
                subscription
            } else {
                additions += planned.filter { ids.add(it.id) }
                subscription.copy(nextPaymentDate = due)
            }
        }
        val result = snapshot.copy(transactions = additions + snapshot.transactions, subscriptions = subscriptions)
        return RenewalResult(result.frozen(), immutable(blocked))
    }
}
