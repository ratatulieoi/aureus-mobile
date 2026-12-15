package com.aureus.moneytracking.platform

import com.aureus.moneytracking.contract.AppNotification
import com.aureus.moneytracking.contract.CategoryCatalog
import com.aureus.moneytracking.contract.LedgerSnapshot
import com.aureus.moneytracking.contract.LedgerState
import com.aureus.moneytracking.contract.NotificationPreferences
import com.aureus.moneytracking.contract.Subscription
import com.aureus.moneytracking.domain.NotificationPlanner
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReminderStateTest {
    private val zone = ZoneId.of("Asia/Jakarta")
    private val morning = Instant.parse("2026-10-01T00:00:00Z")
    private val due = LocalDate.of(2026, 10, 1)
    private val sub = Subscription("sub", "Musik", 59_000, due.minusDays(30), 30, due, "red")
    private val rule = AppNotification("note", "Bayar {name}", "Rp {amount}, {due}", 0, "09:00", listOf(sub.id))
    private val ledger = LedgerSnapshot(
        emptyList(), listOf(sub), CategoryCatalog(emptyList(), emptyList()), listOf(rule), NotificationPreferences(true),
    )
    private val advanced = ledger.copy(subscriptions = listOf(sub.copy(nextPaymentDate = due.plusDays(30))))
    private val first = candidates(ledger).first()
    private val journal = ReminderState(nativeHandoff = true, pending = listOf(first), generation = "one")

    private fun candidates(snapshot: LedgerSnapshot) = NotificationPlanner.plan(snapshot, morning, zone).map {
        PendingReminder(it, checkNotNull(ReminderCoordinator.signature(snapshot, it.notificationId, it.subscriptionId, zone)))
    }

    @Test fun carriedDueDayAndFreshSeriesShareOneChronologicalQueueAndUniqueIds() {
        val future = candidates(advanced)
        assertEquals(first.reminder.id, future.first().reminder.id)
        val selected = journal.select(future.reversed() + first + first)
        assertEquals(64, selected.size)
        assertEquals(first, selected.first())
        assertEquals(future[62].key, selected.last().key)
        assertEquals(64, selected.map { it.key }.distinct().size)
        assertEquals(64, selected.map { it.reminder.id }.distinct().size)
        assertTrue(selected.all { it.reminder.id in 100_000_000..1_999_999_999 })
        assertTrue(selected.zipWithNext().all { (a, b) -> a.reminder.at < b.reminder.at })
    }

    @Test fun validDelayedDeliverySurvivesCheckpointAdvanceButNotEditsOrDisabledRestore() {
        val token = first.token("one")
        fun allowed(snapshot: LedgerSnapshot, now: Instant = first.reminder.at.plusSeconds(90)) =
            journal.authorizes(first, token, LedgerState.Ready(snapshot, "one"), now, zone)
        assertTrue(allowed(advanced))
        assertFalse(allowed(advanced, morning))
        assertFalse(allowed(ledger.copy(notificationPreferences = NotificationPreferences(false))))
        assertFalse(allowed(ledger.copy(notifications = listOf(rule.copy(subscriptionIds = emptyList())))))
        assertFalse(allowed(ledger.copy(notifications = listOf(rule.copy(message = "Tagihan baru")))))
        assertFalse(allowed(ledger.copy(subscriptions = listOf(sub.copy(amount = 60_000)))))
        assertFalse(allowed(ledger.copy(subscriptions = listOf(sub.copy(nextPaymentDate = due.plusDays(1))))))
        assertFalse(allowed(ledger.copy(subscriptions = emptyList())))
        assertFalse(ReminderCoordinator.isCurrent(first, advanced, ZoneId.of("Asia/Makassar")))
    }

    @Test fun staleDispatchedIntentsCannotAuthorizeReplacementWithIdenticalIdsAndTime() {
        val token = first.token("one")
        val restored = LedgerState.Ready(ledger, "two")
        val at = first.reminder.at
        assertFalse(journal.authorizes(first, token, restored, at, zone))
        val replacement = journal.forGeneration("two")
        assertTrue(replacement.nativeHandoff)
        assertTrue(replacement.pending.isEmpty())
        val rescheduled = replacement.copy(pending = listOf(first))
        assertFalse(rescheduled.authorizes(first, token, restored, at, zone))
        assertTrue(rescheduled.authorizes(first, first.token("two"), restored, at, zone))
        val edited = ledger.copy(notifications = listOf(rule.copy(title = "Judul baru")))
        val changed = candidates(edited).first()
        assertEquals(first.key, changed.key)
        assertFalse(journal.copy(pending = listOf(changed)).authorizes(changed, token, LedgerState.Ready(edited, "one"), at, zone))
    }

    @Test fun compatibilityAndNativeDeliveryEvidenceBlockReplay() {
        val beforeMigration = ReminderState(legacyDelivered = setOf(first.key))
        assertTrue(beforeMigration.forGeneration("one").select(listOf(first)).isEmpty())
        val delivered = journal.copy(delivered = setOf(first.key))
        assertTrue(delivered.select(listOf(first)).isEmpty())
        assertFalse(delivered.authorizes(first, first.token("one"), LedgerState.Ready(advanced, "one"), first.reminder.at, zone))
    }
}
