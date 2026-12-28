package com.aureus.moneytracking.platform

import com.aureus.moneytracking.contract.CategoryCatalog
import com.aureus.moneytracking.contract.LedgerSnapshot
import com.aureus.moneytracking.contract.LedgerState
import com.aureus.moneytracking.contract.NotificationPreferences
import com.aureus.moneytracking.contract.Subscription
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReminderStateTest {
    private val zone = ZoneId.of("Asia/Jakarta")
    private val morning = Instant.parse("2026-09-29T00:00:00Z")
    private val due = LocalDate.of(2026, 10, 1)
    private val sub = Subscription("sub", "Musik", 59_000, due.minusDays(30), 30, due, "red")
    private val ledger = LedgerSnapshot(
        emptyList(), listOf(sub), CategoryCatalog(emptyList(), emptyList()), NotificationPreferences(true),
    )
    private val advanced = ledger.copy(subscriptions = listOf(sub.copy(nextPaymentDate = due.plusDays(30))))
    private val first = candidates(ledger).first()
    private val journal = ReminderState(pending = listOf(first), generation = "one")

    private fun candidates(snapshot: LedgerSnapshot) = renewalReminders(snapshot, morning, zone)

    @Test fun carriedAndFutureRenewalsShareOneChronologicalQueueAndUniqueIds() {
        val future = (1L..64L).map { cycle ->
            candidates(ledger.copy(subscriptions = listOf(sub.copy(nextPaymentDate = due.plusDays(30 * cycle))))).single()
        }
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

    @Test fun validDelayedDeliveryRejectsChangedSchedulesAndDisabledRestore() {
        val token = first.token("one")
        fun allowed(snapshot: LedgerSnapshot, now: Instant = first.reminder.at.plusSeconds(90)) =
            journal.authorizes(first, token, LedgerState.Ready(snapshot, "one"), now, zone)
        assertTrue(allowed(ledger))
        assertFalse(allowed(advanced))
        assertFalse(allowed(ledger, morning))
        assertFalse(allowed(ledger.copy(notificationPreferences = NotificationPreferences(false))))
        assertFalse(allowed(ledger.copy(subscriptions = listOf(sub.copy(paused = true)))))
        assertFalse(allowed(ledger.copy(subscriptions = listOf(sub.copy(name = "Baru")))))
        assertFalse(allowed(ledger.copy(subscriptions = listOf(sub.copy(manual = true)))))
        assertFalse(allowed(ledger.copy(subscriptions = listOf(sub.copy(nextPaymentDate = due.plusDays(1))))))
        assertFalse(allowed(ledger.copy(subscriptions = emptyList())))
        assertFalse(ReminderCoordinator.isCurrent(first, ledger, ZoneId.of("Asia/Makassar")))
    }

    @Test fun staleDispatchedIntentsCannotAuthorizeReplacementWithIdenticalIdsAndTime() {
        val token = first.token("one")
        val restored = LedgerState.Ready(ledger, "two")
        val at = first.reminder.at
        assertFalse(journal.authorizes(first, token, restored, at, zone))
        val replacement = journal.forGeneration("two")
        assertEquals("two", replacement.generation)
        assertTrue(replacement.pending.isEmpty())
        val rescheduled = replacement.copy(pending = listOf(first))
        assertFalse(rescheduled.authorizes(first, token, restored, at, zone))
        assertTrue(rescheduled.authorizes(first, first.token("two"), restored, at, zone))
        val edited = ledger.copy(subscriptions = listOf(sub.copy(name = "Nama baru")))
        val changed = candidates(edited).first()
        assertEquals(first.key, changed.key)
        assertFalse(journal.copy(pending = listOf(changed)).authorizes(changed, token, LedgerState.Ready(edited, "one"), at, zone))
    }

    @Test fun nativeDeliveryEvidenceBlocksReplay() {
        val delivered = journal.copy(delivered = setOf(first.key))
        assertTrue(delivered.select(listOf(first)).isEmpty())
        assertFalse(delivered.authorizes(first, first.token("one"), LedgerState.Ready(ledger, "one"), first.reminder.at, zone))
    }
}
