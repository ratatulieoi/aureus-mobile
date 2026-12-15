package com.aureus.moneytracking.ui.history

import com.aureus.moneytracking.contract.BudgetReport
import com.aureus.moneytracking.contract.CategorySummary
import com.aureus.moneytracking.contract.HistoryQuery
import com.aureus.moneytracking.contract.LedgerPeriod
import com.aureus.moneytracking.contract.LedgerSnapshot
import com.aureus.moneytracking.contract.TRANSFER_FEE_CATEGORY
import com.aureus.moneytracking.contract.Transaction
import com.aureus.moneytracking.contract.TransactionType
import com.aureus.moneytracking.contract.TransactionType.EXPENSE
import com.aureus.moneytracking.contract.TransactionType.INCOME
import com.aureus.moneytracking.contract.TransactionType.TRANSFER
import com.aureus.moneytracking.domain.Categories
import com.aureus.moneytracking.domain.LedgerQueries
import com.aureus.moneytracking.domain.folded
import com.aureus.moneytracking.domain.jsTrim
import java.math.BigInteger
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

internal sealed interface HistoryLine {
    val key: String

    class Day(val date: LocalDate, val net: BigInteger) : HistoryLine {
        override val key = "header:$date"
    }

    class Entry(val row: Transaction) : HistoryLine {
        override val key = "transaction:${row.id}"
    }
}

internal class HistoryView(
    val lines: List<HistoryLine>,
    val count: Int,
    val net: BigInteger,
    val income: BigInteger,
    val expense: BigInteger,
    val categories: List<String>,
    val accounts: Map<String, String>,
    val hasTransfers: Boolean,
)

internal fun categoryChoices(snapshot: LedgerSnapshot, type: TransactionType?): List<String> {
    val categories = linkedSetOf<String>()
    for (kind in TransactionType.entries) {
        if (type == null || kind == type) categories += Categories.list(snapshot.categories, kind)
    }
    for (row in snapshot.transactions) {
        if (type == null || row.type == type) categories += row.categoryKey
        if (row.fee > 0 && type != INCOME) categories += TRANSFER_FEE_CATEGORY
    }
    return categories.toList()
}

// Account names are searchable in Riwayat, but must not change the ledger's stored descriptions.
internal fun historyRows(snapshot: LedgerSnapshot, query: HistoryQuery, zone: ZoneId): List<Transaction> {
    val search = query.text.jsTrim().folded()
    if (search.isEmpty()) return LedgerQueries.history(snapshot, query, zone)
    val accounts = snapshot.accounts.filter { search in it.name.folded() }.mapTo(mutableSetOf()) { it.id }
    if (accounts.isEmpty()) return LedgerQueries.history(snapshot, query, zone)
    val rows = LedgerQueries.history(snapshot, query.copy(text = ""), zone)
    val matches = LedgerQueries.history(snapshot, query, zone).mapTo(mutableSetOf()) { it.id }
    return rows.filter { it.id in matches || it.accountId in accounts || it.toAccountId in accounts }
}

internal fun historyView(snapshot: LedgerSnapshot, query: HistoryQuery, now: Instant, zone: ZoneId): HistoryView {
    val rows = historyRows(snapshot, query, zone)
    val scope = if (query.type == null) rows else historyRows(snapshot, query.copy(type = null), zone)
    var income = BigInteger.ZERO
    var expense = BigInteger.ZERO
    for ((month, entries) in scope.groupBy { YearMonth.from(it.date.atZone(zone)) }) {
        val totals = LedgerQueries.summary(
            snapshot.copy(transactions = entries), EXPENSE, LedgerPeriod.Month(month), now, zone,
        )
        income += totals.income
        expense += totals.expense
    }
    val lines = mutableListOf<HistoryLine>()
    var net = BigInteger.ZERO
    for ((date, entries) in rows.groupBy { it.date.atZone(zone).toLocalDate() }) {
        // Let the ledger value the selected rows, including fees and imported future dates.
        val totals = LedgerQueries.summary(
            snapshot.copy(transactions = entries), EXPENSE, LedgerPeriod.Month(YearMonth.from(date)), now, zone,
        )
        val dayNet = totals.income - totals.expense
        net += dayNet
        lines += HistoryLine.Day(date, dayNet)
        entries.mapTo(lines) { HistoryLine.Entry(it) }
    }
    return HistoryView(
        lines, rows.size, net, income, expense, categoryChoices(snapshot, query.type), snapshot.accounts.associate { it.id to it.name },
        rows.any { it.type == TRANSFER },
    )
}

internal class MonthReport(
    val count: Int,
    val income: BigInteger,
    val expense: BigInteger,
    val previousNet: BigInteger?,
    val spending: List<CategorySummary>,
    val earnings: List<CategorySummary>,
    val budget: BudgetReport?,
    val previews: Map<Pair<TransactionType, String>, List<Transaction>>,
    val hasTransfers: Boolean,
) {
    val net = income - expense
}

internal fun monthReport(snapshot: LedgerSnapshot, month: YearMonth, now: Instant, zone: ZoneId): MonthReport {
    val rows = LedgerQueries.history(snapshot, HistoryQuery(month = month), zone)
    val period = LedgerPeriod.Month(month)
    val spending = LedgerQueries.summary(snapshot, EXPENSE, period, now, zone)
    val earnings = LedgerQueries.summary(snapshot, INCOME, period, now, zone)
    val previous = if (rows.isEmpty()) null else {
        LedgerQueries.summary(snapshot, EXPENSE, LedgerPeriod.Month(month.minusMonths(1)), now, zone)
            .takeIf { it.income.signum() > 0 || it.expense.signum() > 0 }
    }
    fun ranked(items: List<CategorySummary>) = items.filter { it.count > 0 }.sortedByDescending { it.amount }
    val previews = mutableMapOf<Pair<TransactionType, String>, MutableList<Transaction>>()
    for (row in rows) {
        val key = when (row.type) {
            TRANSFER -> if (row.fee > 0) EXPENSE to TRANSFER_FEE_CATEGORY else continue
            else -> row.type to row.categoryKey
        }
        val preview = previews.getOrPut(key) { mutableListOf() }
        if (preview.size < 3) preview += row
    }
    return MonthReport(
        rows.size, spending.income, spending.expense, previous?.let { it.income - it.expense },
        ranked(spending.categories), ranked(earnings.categories),
        if (month == YearMonth.from(now.atZone(zone))) LedgerQueries.budgets(snapshot, now, zone) else null,
        previews, rows.any { it.type == TRANSFER },
    )
}

internal fun percentage(amount: BigInteger, total: BigInteger): String {
    if (total.signum() == 0) return "0%"
    val percent = amount.toBigDecimal().movePointRight(2).divide(total.toBigDecimal(), 1, RoundingMode.HALF_UP)
    return when {
        percent.signum() == 0 && amount.signum() > 0 -> "<0,1%"
        percent.toInt() == 100 && amount < total -> ">99,9%"
        else -> percent.stripTrailingZeros().toPlainString().replace('.', ',') + "%"
    }
}
