package com.aureus.moneytracking.ui.history

import com.aureus.moneytracking.contract.CategoryCatalog
import com.aureus.moneytracking.contract.HistoryQuery
import com.aureus.moneytracking.contract.LedgerPeriod
import com.aureus.moneytracking.contract.LedgerSnapshot
import com.aureus.moneytracking.contract.MoneyAccount
import com.aureus.moneytracking.contract.NotificationPreferences
import com.aureus.moneytracking.contract.TRANSFER_FEE_CATEGORY
import com.aureus.moneytracking.contract.Transaction
import com.aureus.moneytracking.contract.TransactionType.EXPENSE
import com.aureus.moneytracking.contract.TransactionType.INCOME
import com.aureus.moneytracking.contract.TransactionType.TRANSFER
import com.aureus.moneytracking.domain.LedgerQueries
import java.math.BigInteger.ZERO
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LedgerPresentationTest {
    private val zone = ZoneId.of("Asia/Jakarta")
    private val now = Instant.parse("2026-01-10T05:00:00Z")
    private val month = YearMonth.of(2026, 1)
    private val empty = LedgerSnapshot(
        emptyList(), emptyList(), CategoryCatalog(listOf("Gaji"), listOf("Belanja", "Tagihan")),
        emptyList(), NotificationPreferences(false),
        accounts = listOf(MoneyAccount("main", "Utama"), MoneyAccount("bank", "Bank")),
    )
    private val salary = Transaction("pay", INCOME, 3_000_000, "Gaji", "Gaji bulanan", Instant.parse("2025-12-31T17:00:00Z"))
    private val spending = Transaction("header:controls", EXPENSE, 125_000, "Belanja", "Belanja mingguan", now, "bank")
    private val transfer = Transaction("2026-01-10", TRANSFER, 1_000_000, "Transfer", "Isi saldo", now, "main", "bank", 2_500)
    private val previous = salary.copy(id = "previous", amount = 200_000, date = salary.date.minusMillis(1))
    private val next = spending.copy(id = "next", amount = 500_000, date = Instant.parse("2026-01-31T17:00:00Z"))
    private val snapshot = empty.copy(transactions = listOf(salary, previous, spending, transfer, next), monthStartDay = 25)

    @Test fun dailyGroupsUseLocalDatesStableNamespacedKeysAndCanonicalSubtotals() {
        val view = historyView(snapshot, HistoryQuery(month = month), now, zone)
        assertEquals(3, view.count)
        assertEquals(listOf("header:2026-01-10", "transaction:header:controls", "transaction:2026-01-10", "header:2026-01-01", "transaction:pay"), view.lines.map { it.key })
        assertEquals(view.lines.size, view.lines.map { it.key }.distinct().size)
        val days = view.lines.filterIsInstance<HistoryLine.Day>()
        assertEquals(listOf(LocalDate.of(2026, 1, 10), LocalDate.of(2026, 1, 1)), days.map { it.date })
        assertEquals(listOf((-127_500).toBigInteger(), 3_000_000.toBigInteger()), days.map { it.net })
        val summary = LedgerQueries.summary(snapshot, EXPENSE, LedgerPeriod.Month(month), now, zone)
        assertEquals(summary.income - summary.expense, view.net)
        assertTrue(view.hasTransfers)
        assertEquals(mapOf("main" to "Utama", "bank" to "Bank"), view.accounts)
    }

    @Test fun everyHistoryFilterUsesTheSharedQueryIncludingDestinationAccountsAndFeeDrills() {
        val queries = listOf(
            HistoryQuery(month, EXPENSE, "Belanja", " MINGGUAN ", "bank"),
            HistoryQuery(month, EXPENSE, TRANSFER_FEE_CATEGORY, " ISI ", "bank"),
            HistoryQuery(type = TRANSFER, accountId = "bank"),
            HistoryQuery(),
            HistoryQuery(month = month.plusMonths(2)),
        )
        for (query in queries) {
            val view = historyView(snapshot, query, now, zone)
            assertEquals(LedgerQueries.history(snapshot, query, zone), view.lines.filterIsInstance<HistoryLine.Entry>().map { it.row })
            assertEquals(view.count, view.lines.count { it is HistoryLine.Entry })
        }
        val fee = historyView(snapshot, queries[1], now, zone)
        assertEquals(listOf(transfer), fee.lines.filterIsInstance<HistoryLine.Entry>().map { it.row })
        assertEquals((-2_500).toBigInteger(), fee.net)
        val cleared = historyView(snapshot, HistoryQuery(), now, zone)
        assertEquals(snapshot.transactions.size, cleared.count)
        assertEquals(ZERO, historyView(snapshot, queries.last(), now, zone).net)
    }

    @Test fun historySubtotalsIgnoreOnlyTypeAndKeepSearchCategoryMonthAndAccountScope() {
        val source = snapshot.copy(transactions = snapshot.transactions + listOf(
            salary.copy(id = "matching", category = "Belanja", description = "Belanja mingguan", accountId = "bank"),
            salary.copy(id = "other-account", category = "Belanja", description = "Belanja mingguan"),
            salary.copy(id = "other-search", category = "Belanja", description = "Bonus", accountId = "bank"),
        ))
        val query = HistoryQuery(month, EXPENSE, "Belanja", "mingguan", "bank")
        for (type in listOf(null, INCOME, EXPENSE, TRANSFER)) {
            val view = historyView(source, query.copy(type = type), now, zone)
            assertEquals(3_000_000.toBigInteger(), view.income)
            assertEquals(125_000.toBigInteger(), view.expense)
        }
        val expenses = historyView(source, query, now, zone)
        assertEquals(1, expenses.count)
        assertEquals((-125_000).toBigInteger(), expenses.net)
        val noTransfers = historyView(source, query.copy(type = TRANSFER), now, zone)
        assertEquals(0, noTransfers.count)
        assertEquals(ZERO, noTransfers.net)
        val fee = historyView(snapshot, HistoryQuery(month, INCOME, TRANSFER_FEE_CATEGORY, "isi", "bank"), now, zone)
        assertEquals(ZERO, fee.income)
        assertEquals(2_500.toBigInteger(), fee.expense)
        val all = historyView(snapshot, HistoryQuery(type = EXPENSE), now, zone)
        assertEquals(3_200_000.toBigInteger(), all.income)
        assertEquals(627_500.toBigInteger(), all.expense)
        val emptyScope = historyView(snapshot, HistoryQuery(text = "tidakditemukan"), now, zone)
        assertEquals(ZERO, emptyScope.income)
        assertEquals(ZERO, emptyScope.expense)
    }

    @Test fun categoryChoicesKeepHistoricCategoriesAndSystemFeesWithoutMixingIncome() {
        val historic = spending.copy(id = "old", category = "Warung")
        val source = snapshot.copy(transactions = snapshot.transactions + historic)
        val expenses = historyView(source, HistoryQuery(type = EXPENSE), now, zone)
        assertTrue(expenses.categories.containsAll(listOf("Belanja", "Tagihan", "Warung", TRANSFER_FEE_CATEGORY)))
        assertFalse(expenses.categories.contains("Gaji"))
        val income = historyView(source, HistoryQuery(type = INCOME), now, zone)
        assertEquals(listOf("Gaji"), income.categories)
        assertFalse(income.hasTransfers)
    }

    @Test fun monthlyReportMatchesCalendarQueriesRanksActiveCategoriesAndCountsFeesOnce() {
        val report = monthReport(snapshot, month, now, zone)
        val spendingSummary = LedgerQueries.summary(snapshot, EXPENSE, LedgerPeriod.Month(month), now, zone)
        val incomeSummary = LedgerQueries.summary(snapshot, INCOME, LedgerPeriod.Month(month), now, zone)
        assertEquals(3, report.count)
        assertEquals(spendingSummary.income, report.income)
        assertEquals(spendingSummary.expense, report.expense)
        assertEquals(2_872_500.toBigInteger(), report.net)
        assertEquals(200_000.toBigInteger(), report.previousNet)
        assertEquals(spendingSummary.categories.filter { it.count > 0 }.sortedByDescending { it.amount }, report.spending)
        assertEquals(incomeSummary.categories.filter { it.count > 0 }.sortedByDescending { it.amount }, report.earnings)
        assertEquals(listOf("Belanja", TRANSFER_FEE_CATEGORY), report.spending.map { it.name })
        assertEquals(report.expense, report.spending.fold(ZERO) { total, category -> total + category.amount })
        for (category in report.spending) {
            val drill = historyView(snapshot, HistoryQuery(month, EXPENSE, category.name), now, zone)
            assertEquals(-category.amount, drill.net)
            assertEquals(category.count.toInt(), drill.count)
        }
    }

    @Test fun reportsIncludeImportedFutureDatesAndStayExactBeyondLong() {
        val large = snapshot.copy(transactions = List(10_000) { index ->
            transfer.copy(id = "t$index", fee = 999_999_999_999_999L, date = Instant.parse("2026-01-31T16:59:59.999Z"))
        })
        val report = monthReport(large, month, now, zone)
        assertEquals("9999999999999990000".toBigInteger(), report.expense)
        assertEquals(-report.expense, report.net)
        assertEquals(ZERO, report.income)
        val history = historyView(large, HistoryQuery(month = month), now, zone)
        assertEquals(report.net, history.net)
        assertEquals(report.expense, history.expense)
        assertEquals(ZERO, history.income)
        assertEquals(10_000, report.count)
    }

    @Test fun emptyAndFeeFreeTransferMonthsDoNotInventCategorySpending() {
        val report = monthReport(empty, month, now, zone)
        assertEquals(0, report.count)
        assertEquals(ZERO, report.income)
        assertEquals(ZERO, report.expense)
        assertEquals(ZERO, report.net)
        assertEquals(null, report.previousNet)
        assertTrue(report.spending.isEmpty())
        assertTrue(report.earnings.isEmpty())
        assertTrue(historyView(empty, HistoryQuery(), now, zone).lines.isEmpty())
        val free = monthReport(empty.copy(transactions = listOf(transfer.copy(fee = 0))), month, now, zone)
        assertEquals(1, free.count)
        assertTrue(free.hasTransfers)
        assertTrue(free.spending.isEmpty())
        assertEquals(ZERO, free.net)
    }

    @Test fun percentagesUseIndonesianDecimalsAndDoNotRoundSmallOrIncompleteSharesToZeroOrWhole() {
        fun percent(amount: Long, total: Long) = percentage(amount.toBigInteger(), total.toBigInteger())
        assertEquals("0%", percent(0, 0))
        assertEquals("0%", percent(0, 10))
        assertEquals("100%", percent(10, 10))
        assertEquals("33,3%", percent(1, 3))
        assertEquals("12,5%", percent(1, 8))
        assertEquals("<0,1%", percent(1, 10_000))
        assertEquals(">99,9%", percent(9_999, 10_000))
    }
}
