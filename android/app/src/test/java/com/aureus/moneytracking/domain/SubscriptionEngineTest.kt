package com.aureus.moneytracking.domain

import com.aureus.moneytracking.contract.*
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SubscriptionEngineTest {
    private val jakarta = ZoneId.of("Asia/Jakarta")
    private val now = Instant.parse("2026-03-15T03:00:00Z")
    private val start = LocalDate.parse("2026-01-01")
    private val first = Subscription(
        "sub-1", "Streaming", 50_000, start, 30, LocalDate.parse("2026-03-15"), "bg-red-200 text-red-800", "bank",
    )
    private val second = first.copy(id = "sub-2", name = "Internet", accountId = "main", color = "bg-blue-200 text-blue-800")
    private val draft = SubscriptionDraft("  Streaming  ", 50_000, start, 30, "bank")
    private val empty = LedgerSnapshot(
        emptyList(), emptyList(), CategoryCatalog(listOf("Gaji"), listOf("Tagihan")), emptyList(),
        NotificationPreferences(true), accounts = listOf(MoneyAccount("main", "Utama"), MoneyAccount("bank", "Bank")),
        budgets = listOf(CategoryBudget("Tagihan", 200_000)), monthStartDay = 25, theme = ThemeMode.DARK,
    )
    private val ledger = empty.copy(subscriptions = listOf(first))
    private val reminder = NotificationDraft(" Bayar {name} ", " Siapkan Rp {amount}, {due}. ", 3, "21:35", listOf("sub-1"))

    @Test fun additionIncludesOneStartDatePaymentAndUsesLocalClockNotTheCurrentOffset() {
        val ny = ZoneId.of("America/New_York")
        val added = SubscriptionEngine.add(empty, draft, "sub-1", "tx-first", Instant.parse("2026-03-15T13:45:32.567891Z"), ny)
        val payment = Transaction(
            "tx-first", TransactionType.EXPENSE, 50_000, "Langganan", "Langganan Baru: Streaming",
            Instant.parse("2026-01-01T14:45:32.567Z"), "bank", recordedOn = LocalDate.parse("2026-03-15"), subscriptionId = "sub-1",
        )
        assertEquals(
            empty.copy(
                transactions = listOf(payment),
                subscriptions = listOf(first.copy(nextPaymentDate = LocalDate.parse("2026-01-31"))),
            ),
            added,
        )
        val future = draft.copy(startDate = LocalDate.parse("2026-04-06"))
        val next = SubscriptionEngine.add(added, future, "sub-2", "tx-next", now, jakarta)
        assertEquals(listOf("sub-1", "sub-2"), next.subscriptions.map { it.id })
        assertEquals("bg-blue-200 text-blue-800", next.subscriptions.last().color)
        assertEquals(listOf("tx-first"), next.transactions.map { it.id })
        assertEquals(future.startDate, next.subscriptions.last().nextPaymentDate)
    }

    @Test fun decliningTheFirstPaymentOrUsingZeroStillAdvancesFromTheStartDay() {
        val declined = SubscriptionEngine.add(empty, draft.copy(createTransactionNow = false), "sub-1", "unused", now, jakarta)
        val both = SubscriptionEngine.add(declined, draft.copy(amount = 0), "sub-2", "unused", now, jakarta)
        assertTrue(both.transactions.isEmpty())
        assertEquals(listOf("2026-01-31", "2026-01-31"), both.subscriptions.map { it.nextPaymentDate.toString() })
        val result = SubscriptionEngine.reconcile(both, now, jakarta)
        assertEquals(listOf("renewal_sub-1_2026-01-31", "renewal_sub-1_2026-03-02"), result.snapshot.transactions.map { it.id })
        assertEquals(listOf("2026-04-01", "2026-04-01"), result.snapshot.subscriptions.map { it.nextPaymentDate.toString() })
        assertTrue(result.blocked.isEmpty())
    }

    @Test fun aRejectedFirstPaymentOrInvalidDraftCannotLeaveASubscriptionBehind() {
        val original = SubscriptionEngine.add(empty, draft, "sub-1", "tx-first", now, jakarta)
        assertThrows(BackupValidationException::class.java) {
            SubscriptionEngine.add(original, draft, "sub-2", "tx-first", now, jakarta)
        }
        assertThrows(BackupValidationException::class.java) {
            SubscriptionEngine.add(original, draft, "sub-1", "tx-next", now, jakarta)
        }
        for (invalid in listOf(
            draft.copy(name = " "), draft.copy(name = "x".repeat(101)), draft.copy(amount = -1),
            draft.copy(amount = 1_000_000_000_000_000L), draft.copy(cycleDays = 0), draft.copy(cycleDays = 36_601),
            draft.copy(startDate = LocalDate.parse("9999-12-01"), cycleDays = 31), draft.copy(accountId = "missing"),
        )) {
            assertThrows(BackupValidationException::class.java) {
                SubscriptionEngine.add(original, invalid, "sub-2", "tx-next", now, jakarta)
            }
        }
        assertEquals(listOf("tx-first"), original.transactions.map { it.id })
        assertEquals(listOf("sub-1"), original.subscriptions.map { it.id })
    }

    @Test fun updatesAndMovesKeepColorOrderAndUnrelatedLedgerFields() {
        val third = first.copy(id = "sub-3", name = "Musik")
        val original = ledger.copy(subscriptions = listOf(first, second, third))
        val moved = SubscriptionEngine.reorder(original, "sub-1", "sub-3")
        assertEquals(original.copy(subscriptions = listOf(second, third, first)), moved)
        assertEquals(original, SubscriptionEngine.reorder(moved, "sub-1", "sub-2"))
        assertEquals(original, SubscriptionEngine.reorder(original, "sub-1", "sub-1"))
        val edited = second.copy(name = "Internet rumah", accountId = "bank", amount = 250_000, nextPaymentDate = start)
        assertEquals(
            original.copy(subscriptions = listOf(first, edited, third)),
            SubscriptionEngine.update(original, edited.copy(name = " Internet rumah ")),
        )
        for (bad in listOf(first.copy(accountId = "unknown"), first.copy(nextPaymentDate = start.minusDays(1)), first.copy(id = "unknown"))) {
            assertThrows(BackupValidationException::class.java) { SubscriptionEngine.update(original, bad) }
        }
        assertThrows(BackupValidationException::class.java) { SubscriptionEngine.reorder(original, "sub-1", "unknown") }
        assertThrows(BackupValidationException::class.java) { SubscriptionEngine.delete(original, "unknown") }
    }

    @Test fun editsPreserveAssignmentsInDraftOrderAndDeletionUnlinksWithoutErasingHistoryOrRules() {
        val initial = SubscriptionEngine.reconcile(ledger.copy(subscriptions = listOf(first, second)), now, jakarta).snapshot
        val linked = SubscriptionEngine.addNotification(initial, "r1", reminder)
        val another = SubscriptionEngine.addNotification(linked, "r2", reminder.copy(title = "Tagihan {name}"))
        val links = mutableListOf("sub-2", "sub-1")
        val edited = SubscriptionEngine.updateNotification(another, "r1", reminder.copy(daysBefore = 1, subscriptionIds = links))
        links.clear()
        val expected = AppNotification("r1", "Bayar {name}", "Siapkan Rp {amount}, {due}.", 1, "21:35", listOf("sub-2", "sub-1"))
        assertEquals(listOf(expected, another.notifications.last()), edited.notifications)
        val deleted = SubscriptionEngine.delete(edited, "sub-1")
        assertEquals(listOf("sub-2"), deleted.subscriptions.map { it.id })
        assertEquals(listOf(listOf("sub-2"), emptyList()), deleted.notifications.map { it.subscriptionIds })
        assertEquals(initial.transactions, deleted.transactions)
        assertEquals(initial.notificationPreferences, deleted.notificationPreferences)
        val removed = SubscriptionEngine.deleteNotification(deleted, "r1")
        assertEquals(deleted.copy(notifications = listOf(deleted.notifications.last())), removed)
        val off = ledger.copy(notificationPreferences = NotificationPreferences(false))
        assertEquals(off.notificationPreferences, SubscriptionEngine.addNotification(off, "r", reminder).notificationPreferences)
    }

    @Test fun badRulesUnknownReferencesAndDuplicateContentAreRejected() {
        val linked = SubscriptionEngine.addNotification(ledger, "r1", reminder)
        for (bad in listOf(
            reminder.copy(title = " "), reminder.copy(title = "x".repeat(101)), reminder.copy(message = "x".repeat(501)),
            reminder.copy(daysBefore = -1), reminder.copy(daysBefore = 36_601), reminder.copy(time = "9:00"),
            reminder.copy(time = "24:00"), reminder.copy(time = "09:00:00"), reminder.copy(time = "21:60"),
            reminder.copy(subscriptionIds = listOf("unknown")), reminder.copy(subscriptionIds = listOf("sub-1", "sub-1")),
        )) {
            assertThrows(BackupValidationException::class.java) { SubscriptionEngine.updateNotification(linked, "r1", bad) }
        }
        assertThrows(BackupValidationException::class.java) { SubscriptionEngine.addNotification(linked, "r1", reminder.copy(daysBefore = 1)) }
        assertThrows(BackupValidationException::class.java) { SubscriptionEngine.addNotification(linked, "r2", reminder.copy(subscriptionIds = emptyList())) }
        assertThrows(BackupValidationException::class.java) { SubscriptionEngine.updateNotification(linked, "missing", reminder) }
        assertThrows(BackupValidationException::class.java) { SubscriptionEngine.deleteNotification(linked, "missing") }
    }

    @Test fun assignmentsCanStillChangeForIdenticalRulesRetainedFromABackup() {
        val rule = AppNotification("r1", "Bayar {name}", "Siapkan Rp {amount}, {due}.", 3, "21:35", listOf("sub-1"))
        val restored = ledger.copy(notifications = listOf(rule, rule.copy(id = "r2")))
        val edited = SubscriptionEngine.updateNotification(restored, "r1", reminder.copy(subscriptionIds = emptyList()))
        assertEquals(listOf(rule.copy(subscriptionIds = emptyList()), rule.copy(id = "r2")), edited.notifications)
    }

    @Test fun renewalsAreDueOnTheLocalDayEvenBeforeNoonAndUseTheSubscriptionAccount() {
        val justBefore = Instant.parse("2026-03-14T16:59:59.999Z")
        val midnight = Instant.parse("2026-03-14T17:00:00Z")
        assertEquals(ledger, SubscriptionEngine.reconcile(ledger, justBefore, jakarta).snapshot)
        assertEquals(ledger, SubscriptionEngine.reconcile(ledger, midnight, ZoneOffset.UTC).snapshot)
        val charged = SubscriptionEngine.reconcile(ledger, midnight, jakarta)
        assertEquals(
            Transaction(
                "renewal_sub-1_2026-03-15", TransactionType.EXPENSE, 50_000, "Langganan", "Perpanjangan: Streaming",
                Instant.parse("2026-03-15T05:00:00Z"), "bank", subscriptionId = "sub-1",
            ),
            charged.snapshot.transactions.single(),
        )
        assertEquals(LocalDate.parse("2026-04-14"), charged.snapshot.subscriptions.single().nextPaymentDate)
        assertEquals(charged, SubscriptionEngine.reconcile(charged.snapshot, now, jakarta))
        val deleted = charged.snapshot.copy(transactions = emptyList())
        assertEquals(deleted, SubscriptionEngine.reconcile(deleted, now, jakarta).snapshot)
    }

    @Test fun overlappingCatchUpKeepsExistingEditedIdsAndAddsOnlyMissingOccurrencesInLedgerOrder() {
        val older = first.copy(nextPaymentDate = start)
        val existing = Transaction(
            "renewal_sub-1_2026-01-31", TransactionType.EXPENSE, 49_000, "Langganan", "Sudah dibayar",
            Instant.parse("2026-01-31T05:00:00Z"), "bank",
        )
        val stale = ledger.copy(subscriptions = listOf(older, second), transactions = listOf(existing))
        val result = SubscriptionEngine.reconcile(stale, now, jakarta)
        assertEquals(
            listOf("renewal_sub-1_2026-01-01", "renewal_sub-1_2026-03-02", "renewal_sub-2_2026-03-15", "renewal_sub-1_2026-01-31"),
            result.snapshot.transactions.map { it.id },
        )
        assertEquals(existing, result.snapshot.transactions.last())
        assertEquals(listOf("2026-04-01", "2026-04-14"), result.snapshot.subscriptions.map { it.nextPaymentDate.toString() })
        assertEquals(result, SubscriptionEngine.reconcile(stale.copy(transactions = result.snapshot.transactions), now, jakarta))
    }

    @Test fun leapDaysAndDaylightChangesUseScheduledLocalNoon() {
        fun daily(day: String, end: String): List<String> {
            val date = LocalDate.parse(day)
            val subscription = first.copy(startDate = date, nextPaymentDate = date, cycleDays = 1)
            val result = SubscriptionEngine.reconcile(ledger.copy(subscriptions = listOf(subscription)), Instant.parse(end), ZoneId.of("America/New_York"))
            return result.snapshot.transactions.map { it.date.toString() }
        }
        assertEquals(
            listOf("2024-02-28T17:00:00Z", "2024-02-29T17:00:00Z", "2024-03-01T17:00:00Z"),
            daily("2024-02-28", "2024-03-01T15:00:00Z"),
        )
        assertEquals(
            listOf("2026-03-07T17:00:00Z", "2026-03-08T16:00:00Z", "2026-03-09T16:00:00Z"),
            daily("2026-03-07", "2026-03-09T15:00:00Z"),
        )
    }

    @Test fun oneThousandIsAllowedButOneMoreBlocksOnlyThatSubscriptionEvenWhenFree() {
        val startDay = LocalDate.parse("2024-01-01")
        val overdue = first.copy(startDate = startDay, nextPaymentDate = startDay, cycleDays = 1)
        val allowed = overdue.copy(id = "limit", nextPaymentDate = LocalDate.parse("2024-01-02"))
        val free = overdue.copy(id = "free", amount = 0)
        val input = ledger.copy(subscriptions = listOf(overdue, allowed, free))
        val result = SubscriptionEngine.reconcile(input, Instant.parse("2026-09-27T00:00:00Z"), jakarta)
        assertEquals(listOf("sub-1", "free"), result.blocked)
        assertEquals(listOf(overdue, allowed.copy(nextPaymentDate = LocalDate.parse("2026-09-28")), free), result.snapshot.subscriptions)
        assertEquals(1_000, result.snapshot.transactions.size)
        assertEquals("renewal_limit_2024-01-02", result.snapshot.transactions.first().id)
        assertEquals("renewal_limit_2026-09-27", result.snapshot.transactions.last().id)
        assertTrue(result.snapshot.transactions.all { it.id.startsWith("renewal_limit_") })
    }

    @Test fun aCheckpointBeyondTheSupportedCalendarBlocksWithoutPartialHistory() {
        val late = first.copy(nextPaymentDate = LocalDate.parse("9999-12-30"), cycleDays = 1)
        val input = ledger.copy(subscriptions = listOf(late))
        val result = SubscriptionEngine.reconcile(input, Instant.parse("9999-12-31T00:00:00Z"), ZoneOffset.UTC)
        assertEquals(RenewalResult(input, listOf("sub-1")), result)
    }

    @Test fun fullLengthRenewalKeysRemainDistinctAndInvalidRestoredSchedulesNeverRun() {
        val prefix = "s".repeat(108)
        val input = ledger.copy(subscriptions = listOf(first.copy(id = prefix + "a"), second.copy(id = prefix + "b")))
        val result = SubscriptionEngine.reconcile(input, now, jakarta)
        assertEquals(
            listOf("renewal_${prefix}a_2026-03-15", "renewal_${prefix}b_2026-03-15"),
            result.snapshot.transactions.map { it.id },
        )
        assertEquals(listOf(128, 128), result.snapshot.transactions.map { it.id.length })
        for (bad in listOf(
            first.copy(id = "s".repeat(110)), first.copy(id = "bad id"), first.copy(amount = -1), first.copy(cycleDays = 0),
            first.copy(cycleDays = -1), first.copy(accountId = "missing"), first.copy(nextPaymentDate = start.minusDays(1)),
        )) {
            assertThrows(BackupValidationException::class.java) {
                SubscriptionEngine.reconcile(ledger.copy(subscriptions = listOf(second, bad)), now, jakarta)
            }
        }
    }
}
