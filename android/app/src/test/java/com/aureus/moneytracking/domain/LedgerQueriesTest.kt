package com.aureus.moneytracking.domain

import com.aureus.moneytracking.contract.*
import com.aureus.moneytracking.contract.TransactionType.*
import java.math.BigInteger
import java.math.BigInteger.ZERO
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset.UTC
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class LedgerQueriesTest {
    private val jakarta = ZoneId.of("Asia/Jakarta")
    private val now = Instant.parse("2026-01-10T05:00:00Z")
    private val january = YearMonth.of(2026, 1)
    private val empty = LedgerSnapshot(
        emptyList(), emptyList(), CategoryCatalog(listOf("Gaji"), listOf("Tagihan", "Belanja", "Hiburan")),
        emptyList(), NotificationPreferences(false),
        accounts = listOf(MoneyAccount("main", "Utama", 200_000), MoneyAccount("bank", "Bank", -20_000), MoneyAccount("cash", "Tunai", 99)),
    )
    private val salary = Transaction("pay", INCOME, 3_000_000, "Gaji", "Gaji bulanan", Instant.parse("2026-01-05T02:00:00Z"))
    private val groceries = Transaction("food", EXPENSE, 125_000, "Belanja", "Belanja mingguan", Instant.parse("2026-01-07T03:00:00Z"), "bank")
    private val transfer = Transaction("send", TRANSFER, 1_000_000, "Transfer", "Isi saldo", now, "main", "bank", 2_500)
    private val reverse = transfer.copy(id = "return", amount = 75_000, accountId = "bank", toAccountId = "main", fee = 0)
    private val renewal = Transaction("renew", EXPENSE, 30_000, "Langganan", "Musik", now)
    private val removed = Transaction("old", EXPENSE, 5_000, "Warung", "Kopi", Instant.parse("2026-01-10T16:59:59.999Z"))
    private val tomorrow = groceries.copy(id = "future", amount = 500_000, date = Instant.parse("2026-01-10T17:00:00Z"))
    private val ledger = empty.copy(transactions = listOf(salary, groceries, transfer, reverse, renewal, removed, tomorrow))

    @Test fun balancesChargeOnlyTheSourceAndIgnoreFutureDaysWhilePreservingUntouchedAccounts() {
        val balances = LedgerQueries.balances(ledger, now, jakarta)
        assertEquals(mapOf("main" to 2_237_500.toBigInteger(), "bank" to 780_000.toBigInteger(), "cash" to 99.toBigInteger()), balances)
        assertEquals(280_000.toBigInteger(), LedgerQueries.balances(ledger, tomorrow.date, jakarta)["bank"])
        assertEquals(280_000.toBigInteger(), LedgerQueries.balances(ledger, now, UTC)["bank"])
        assertThrows(UnsupportedOperationException::class.java) { (balances as MutableMap<*, *>).clear() }
    }

    @Test fun historicalAndSystemCategoriesReconcileToSpendingAndTransfersNeverInflateCashFlow() {
        val summary = LedgerQueries.summary(ledger, EXPENSE, LedgerPeriod.AllThroughToday, now, jakarta)
        assertEquals(3_000_000.toBigInteger(), summary.income)
        assertEquals(162_500.toBigInteger(), summary.expense)
        assertEquals(
            listOf(
                CategorySummary("Belanja", 125_000.toBigInteger(), 1),
                CategorySummary("Biaya transfer", 2_500.toBigInteger(), 1),
                CategorySummary("Langganan", 30_000.toBigInteger(), 1),
                CategorySummary("Warung", 5_000.toBigInteger(), 1),
                CategorySummary("Tagihan", ZERO, 0), CategorySummary("Hiburan", ZERO, 0),
            ),
            summary.categories,
        )
        val income = LedgerQueries.summary(ledger, INCOME, LedgerPeriod.Month(january), now, jakarta)
        assertEquals(LedgerSummary(3_000_000.toBigInteger(), 662_500.toBigInteger(), listOf(CategorySummary("Gaji", 3_000_000.toBigInteger(), 1))), income)
        val transfers = LedgerQueries.summary(ledger, TRANSFER, LedgerPeriod.Rolling(1), now, jakarta)
        assertEquals(LedgerSummary(ZERO, 37_500.toBigInteger(), listOf(CategorySummary("Transfer", 1_075_000.toBigInteger(), 2))), transfers)
        val noFee = LedgerQueries.summary(empty.copy(transactions = listOf(reverse)), EXPENSE, LedgerPeriod.Rolling(1), now, jakarta)
        assertEquals(ZERO, noFee.income)
        assertEquals(ZERO, noFee.expense)
        assertTrue(noFee.categories.all { it.count == 0L })
    }

    @Test fun aLegacyExpenseWithTheFeeNameAndAnActualFeeShareOneBreakdownAndDrillDown() {
        val oldFee = groceries.copy(category = "Biaya transfer", amount = 500)
        val data = empty.copy(
            categories = CategoryCatalog(emptyList(), listOf("Biaya transfer")),
            transactions = listOf(oldFee, transfer, reverse),
            budgets = listOf(CategoryBudget("Biaya transfer", 5_000)),
        )
        validateLedger(data)
        val report = LedgerQueries.summary(data, EXPENSE, LedgerPeriod.Month(january), now, jakarta)
        assertEquals(LedgerSummary(ZERO, 3_000.toBigInteger(), listOf(CategorySummary("Biaya transfer", 3_000.toBigInteger(), 2))), report)
        assertEquals(3_000.toBigInteger(), LedgerQueries.budgets(data, now, jakarta).items.single().spent)
        val query = HistoryQuery(january, EXPENSE, "Biaya transfer")
        assertEquals(listOf(transfer, oldFee), LedgerQueries.history(data, query, jakarta))
        assertEquals(listOf(transfer, reverse), LedgerQueries.history(data, HistoryQuery(type = TRANSFER), jakarta))
    }

    @Test fun editsAndDeletionRecomputeBothSidesAndLeaveTheIndependentFavoriteAlone() {
        val favorite = TransactionTemplate("pin", TRANSFER, 1_000_000, "Transfer", "Isi saldo", "main", "bank", 2_500)
        val saved = empty.copy(transactions = listOf(transfer), templates = listOf(favorite))
        val edited = saved.copy(transactions = listOf(transfer.copy(amount = 20_000, fee = 100, toAccountId = "cash")))
        assertEquals(mapOf("main" to 179_900.toBigInteger(), "bank" to (-20_000).toBigInteger(), "cash" to 20_099.toBigInteger()),
            LedgerQueries.balances(edited, now, jakarta))
        assertEquals(100.toBigInteger(), LedgerQueries.summary(edited, EXPENSE, LedgerPeriod.Rolling(1), now, jakarta).expense)
        val deleted = edited.copy(transactions = emptyList())
        assertEquals(200_000.toBigInteger(), LedgerQueries.balances(deleted, now, jakarta)["main"])
        assertEquals(ZERO, LedgerQueries.summary(deleted, EXPENSE, LedgerPeriod.AllThroughToday, now, jakarta).expense)
        val day = LocalDate.of(2026, 1, 11)
        assertEquals(TransactionDraft(TRANSFER, 1_000_000, "Transfer", "Isi saldo", day, "main", "bank", 2_500),
            deleted.templates.single().draft(day))
    }

    @Test fun lifetimeFrequencyWinsEvenWhenTheSelectedDayIsEmptyAndCatalogOrderBreaksTies() {
        val rows = listOf(
            groceries.copy(id = "a", category = "Hiburan"), groceries.copy(id = "b", category = "Tagihan"), groceries,
            groceries.copy(id = "c", amount = 1), salary.copy(category = "Hiburan"),
        )
        val summary = LedgerQueries.summary(empty.copy(transactions = rows), EXPENSE, LedgerPeriod.Rolling(1), now, jakarta)
        assertEquals(listOf("Belanja", "Tagihan", "Hiburan"), summary.categories.map { it.name })
        assertTrue(summary.categories.all { it.count == 0L && it.amount == ZERO })
        assertEquals(ZERO, summary.income)
        assertEquals(ZERO, summary.expense)
    }

    @Test fun inclusiveRollingPeriodsUseLocalDaysNotElapsedHours() {
        val ny = ZoneId.of("America/New_York")
        val today = Instant.parse("2026-03-09T04:05:00Z")
        for (days in listOf(1, 7, 14, 30, 90, 180, 365)) {
            val first = LocalDate.of(2026, 3, 9).minusDays(days - 1L).atStartOfDay(ny).toInstant()
            val rows = listOf(
                groceries.copy(id = "first", date = first, amount = 1),
                groceries.copy(id = "before", date = first.minusMillis(1), amount = 2),
                groceries.copy(id = "last", date = Instant.parse("2026-03-10T03:59:59.999Z"), amount = 4),
                groceries.copy(id = "after", date = Instant.parse("2026-03-10T04:00:00Z"), amount = 8),
            )
            assertEquals(5.toBigInteger(), LedgerQueries.summary(empty.copy(transactions = rows), EXPENSE, LedgerPeriod.Rolling(days), today, ny).expense)
        }
        assertThrows(IllegalArgumentException::class.java) { LedgerQueries.summary(ledger, INCOME, LedgerPeriod.Rolling(0), now, jakarta) }
    }

    @Test fun historyCombinesLocalMonthTypeAccountCategoryAndCaseFoldedSearchInStableOrder() {
        fun ids(query: HistoryQuery) = LedgerQueries.history(ledger, query, jakarta).map { it.id }
        assertEquals(listOf("future", "old", "send", "return", "renew", "food", "pay"), ids(HistoryQuery()))
        assertEquals(listOf("future", "send", "return", "food"), ids(HistoryQuery(accountId = "bank")))
        assertEquals(listOf("send", "return"), ids(HistoryQuery(month = january, type = TRANSFER, accountId = "main")))
        assertEquals(listOf("send"), ids(HistoryQuery(january, EXPENSE, "Biaya transfer", "  ISI saldo  ", "bank")))
        assertEquals(listOf("send"), ids(HistoryQuery(category = "Biaya transfer")))
        assertEquals(listOf("future", "food"), ids(HistoryQuery(january, EXPENSE, "Belanja", "MINGGUAN belanja", "bank")))
        assertEquals(listOf("old"), ids(HistoryQuery(text = "  WARUNG\uFEFF")))
        assertTrue(ids(HistoryQuery(category = "Belanja", accountId = "main")).isEmpty())
        assertTrue(ids(HistoryQuery(month = january.minusMonths(1))).isEmpty())
        assertTrue(ids(HistoryQuery(type = INCOME, category = "Biaya transfer")).isEmpty())
    }

    @Test fun recentReusesTheNewestPairOnceAcrossAccountsAndKeepsTenWithoutUsingTheDashboardPeriod() {
        val rows = (1L..12L).map { groceries.copy(id = "id$it", amount = it, date = now.plusSeconds(it)) }
        val newest = groceries.copy(id = "new", amount = 12, description = "  BELANJA MINGGUAN  ", date = now.plusSeconds(13), accountId = "main")
        val source = empty.copy(transactions = rows + listOf(newest, salary.copy(category = "Belanja"), renewal, removed))
        assertEquals(listOf("new", "id11", "id10", "id9", "id8", "id7", "id6", "id5", "id4", "id3"),
            LedgerQueries.recent(source, EXPENSE, "Belanja").map { it.id })
        assertTrue(LedgerQueries.recent(source, EXPENSE, "Langganan").isEmpty())
        assertTrue(LedgerQueries.recent(source, EXPENSE, "Tagihan").isEmpty())
    }

    @Test fun paydayClampsIndependentlyEachMonthAcrossLeapDaysAndYearBoundaries() {
        fun check(day: Int, at: String, start: String, end: String) {
            val report = LedgerQueries.budgets(empty.copy(monthStartDay = day), Instant.parse(at), jakarta)
            assertEquals(BudgetReport(LocalDate.parse(start), LocalDate.parse(end), emptyList()), report)
        }
        check(31, "2024-02-28T16:59:59.999Z", "2024-01-31", "2024-02-28")
        check(31, "2024-02-28T17:00:00Z", "2024-02-29", "2024-03-30")
        check(31, "2025-02-28T03:00:00Z", "2025-02-28", "2025-03-30")
        check(31, "2025-03-31T03:00:00Z", "2025-03-31", "2025-04-29")
        check(25, "2026-01-03T03:00:00Z", "2025-12-25", "2026-01-24")
        check(1, "2025-12-31T17:00:00Z", "2026-01-01", "2026-01-31")
    }

    @Test fun spendingStartsAtPaydayEndsTodayAndCountsOnlyBudgetedExpensesAndFees() {
        val onPayday = groceries.copy(id = "first", date = Instant.parse("2025-12-24T17:00:00Z"), amount = 25_000)
        val before = groceries.copy(id = "before", date = onPayday.date.minusMillis(1))
        val budgeted = ledger.copy(
            transactions = ledger.transactions + onPayday + before + salary.copy(id = "other", category = "Belanja"),
            monthStartDay = 25,
            budgets = listOf(CategoryBudget("Belanja", 100_000), CategoryBudget("Langganan", 40_000),
                CategoryBudget("Biaya transfer", 2_500), CategoryBudget("Hiburan", 10_000)),
        )
        validateLedger(budgeted)
        val report = LedgerQueries.budgets(budgeted, now, jakarta)
        assertEquals(listOf(150_000, 30_000, 2_500, 0).map { it.toBigInteger() }, report.items.map { it.spent })
        assertEquals((-50_000).toBigInteger(), report.items.first().let { it.budget.amount.toBigInteger() - it.spent })
        assertEquals(662_500.toBigInteger(), LedgerQueries.summary(budgeted, EXPENSE, LedgerPeriod.Month(january), now, jakarta).expense)
    }

    @Test fun moneyDoesNotOverflowLongEvenWithLargeTransferPrincipalsAndFees() {
        val large = empty.copy(
            transactions = List(10_000) { transfer.copy(id = "tx$it", amount = 999_999_999_999_999L, fee = 999_999_999_999_999L) },
            budgets = listOf(CategoryBudget("Biaya transfer", 1)),
        )
        val total = BigInteger("9999999999999990000")
        val balances = LedgerQueries.balances(large, now, jakarta)
        assertEquals(BigInteger("-19999999999999780000"), balances["main"])
        assertEquals(BigInteger("9999999999999970000"), balances["bank"])
        val summary = LedgerQueries.summary(large, EXPENSE, LedgerPeriod.AllThroughToday, now, jakarta)
        assertEquals(total, summary.expense)
        assertEquals(ZERO, summary.income)
        assertEquals(CategorySummary("Biaya transfer", total, 10_000), summary.categories.first())
        assertEquals(total, LedgerQueries.budgets(large, now, jakarta).items.single().spent)
    }

    @Test fun reportsAndCsvUseTheSameLocalCalendarMonthAndDoNotSplitTransfers() {
        val first = salary.copy(date = Instant.parse("2025-12-31T17:00:00Z"))
        val before = salary.copy(id = "prev", description = "Desember", date = first.date.minusMillis(1))
        val last = transfer.copy(date = Instant.parse("2026-01-31T16:59:59.999Z"))
        val next = groceries.copy(id = "next", description = "Februari", date = last.date.plusMillis(1))
        val data = empty.copy(transactions = listOf(before, first, groceries, last, next), monthStartDay = 25)
        val rows = LedgerQueries.history(data, HistoryQuery(month = january), jakarta)
        assertEquals(listOf("send", "food", "pay"), rows.map { it.id })
        assertEquals(listOf("next", "send", "food"), LedgerQueries.history(data, HistoryQuery(month = january), UTC).map { it.id })
        val csv = LedgerQueries.monthlyCsv(data, january, jakarta)
        assertTrue(csv.contains("Pemasukan,Rp 3.000.000\r\nPengeluaran,Rp 127.500\r\nSaldo,Rp 2.872.500"))
        assertFalse(csv.contains("Desember"))
        assertFalse(csv.contains("Februari"))
        val details = csv.split("\r\n").takeLast(3)
        assertTrue(details[0].contains("31/1/2026,Transfer,Rp 1.000.000,Transfer,Isi saldo,Utama,Bank,Rp 2.500"))
        assertTrue(details[1].contains("Belanja mingguan"))
        assertTrue(details[2].contains("Gaji bulanan"))
    }
}
