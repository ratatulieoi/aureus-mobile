package com.aureus.moneytracking.domain

import com.aureus.moneytracking.contract.*
import com.aureus.moneytracking.contract.TransactionType.*
import java.math.BigInteger
import java.math.BigInteger.ZERO
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.Collections

object LedgerQueries {
    private fun Transaction.day(zone: ZoneId) = date.atZone(zone).toLocalDate()

    // A fee belongs to the transfer. Never create a second row or report the principal as spending.
    private val Transaction.expenseCategory: String?
        get() = when (type) {
            EXPENSE -> categoryKey
            TRANSFER -> if (fee > 0) TRANSFER_FEE_CATEGORY else null
            INCOME -> null
        }

    private val Transaction.spending: BigInteger
        get() = when (type) {
            EXPENSE -> amount.toBigInteger()
            TRANSFER -> fee.toBigInteger()
            INCOME -> ZERO
        }

    private fun Transaction.categoryFor(kind: TransactionType): String? = when {
        kind == EXPENSE -> expenseCategory
        kind == type -> categoryKey
        else -> null
    }

    fun summary(
        snapshot: LedgerSnapshot, type: TransactionType, period: LedgerPeriod, now: Instant, zone: ZoneId,
    ): LedgerSummary {
        val today = now.atZone(zone).toLocalDate()
        val rows = when (period) {
            LedgerPeriod.AllThroughToday -> snapshot.transactions.filter { it.day(zone) <= today }
            is LedgerPeriod.Rolling -> {
                require(period.days in setOf(1, 7, 14, 30, 90, 180, 365)) { "Periode tidak valid" }
                val start = today.minusDays(period.days - 1L)
                snapshot.transactions.filter { it.day(zone) in start..today }
            }
            is LedgerPeriod.Month -> snapshot.transactions.filter { YearMonth.from(it.day(zone)) == period.value }
        }
        return summarize(snapshot, type, rows)
    }

    private fun summarize(snapshot: LedgerSnapshot, type: TransactionType, rows: List<Transaction>): LedgerSummary {
        val frequency = snapshot.transactions.asSequence().mapNotNull { it.categoryFor(type) }.groupingBy { it }.eachCount()
        val categories = linkedMapOf<String, CategorySummary>()
        for (name in Categories.list(snapshot.categories, type)) categories[name] = CategorySummary(name, ZERO, 0)
        var income = ZERO
        var expense = ZERO
        for (row in rows) {
            if (row.type == INCOME) income += row.amount.toBigInteger()
            val spent = row.spending
            expense += spent
            val name = row.categoryFor(type) ?: continue
            val value = if (type == EXPENSE) spent else row.amount.toBigInteger()
            val previous = categories[name]
            categories[name] = CategorySummary(name, (previous?.amount ?: ZERO) + value, (previous?.count ?: 0L) + 1)
        }
        // Stable sorting keeps the catalog order on ties, then the first occurrence of each historical name.
        val ranked = categories.values.sortedByDescending { frequency[it.name] ?: 0 }
        return LedgerSummary(income, expense, immutable(ranked))
    }

    fun history(snapshot: LedgerSnapshot, query: HistoryQuery, zone: ZoneId): List<Transaction> {
        val search = query.text.jsTrim().folded()
        val categories = query.category?.let { query.categories + it } ?: query.categories
        val rows = snapshot.transactions.filter { row ->
            val feeMatch = row.type == TRANSFER && row.fee > 0 && TRANSFER_FEE_CATEGORY in categories
            (query.month == null || YearMonth.from(row.day(zone)) == query.month) &&
                (query.accountId == null || query.accountId == row.accountId || query.accountId == row.toAccountId) &&
                (query.type == null || query.type == row.type || query.type == EXPENSE && feeMatch) &&
                (categories.isEmpty() || row.categoryKey in categories || feeMatch) &&
                (search.isEmpty() || "${row.description} ${row.categoryKey.categoryLabel}".folded().contains(search) ||
                    row.type == TRANSFER && row.fee > 0 && TRANSFER_FEE_CATEGORY.folded().contains(search))
        }
        return immutable(rows.sortedByDescending { it.date })
    }

    fun recent(snapshot: LedgerSnapshot, type: TransactionType, category: String): List<Transaction> {
        if (category == "Langganan") return emptyList()
        val suggestions = snapshot.transactions.asSequence()
            .filter { it.type == type && it.category == category }
            .sortedByDescending { it.date }
            .distinctBy { it.amount to it.description.jsTrim().folded() }
            .take(10)
        return immutable(suggestions.toList())
    }

    fun balances(snapshot: LedgerSnapshot, now: Instant, zone: ZoneId): Map<String, BigInteger> {
        val today = now.atZone(zone).toLocalDate()
        val totals = snapshot.accounts.associateTo(linkedMapOf()) { it.id to it.openingBalance.toBigInteger() }
        for (row in snapshot.transactions) {
            if (row.day(zone) > today) continue
            val amount = row.amount.toBigInteger()
            val source = totals.getValue(row.accountId)
            totals[row.accountId] = when (row.type) {
                INCOME -> source + amount
                EXPENSE -> source - amount
                TRANSFER -> {
                    val destination = requireNotNull(row.toAccountId)
                    totals[destination] = totals.getValue(destination) + amount
                    source - amount - row.spending
                }
            }
        }
        return Collections.unmodifiableMap(totals)
    }

    fun budgets(snapshot: LedgerSnapshot, now: Instant, zone: ZoneId): BudgetReport {
        val today = now.atZone(zone).toLocalDate()
        val month = YearMonth.from(today)
        fun payday(value: YearMonth): LocalDate = value.atDay(minOf(snapshot.monthStartDay, value.lengthOfMonth()))
        val firstMonth = if (today < payday(month)) month.minusMonths(1) else month
        val start = payday(firstMonth)
        val end = payday(firstMonth.plusMonths(1)).minusDays(1)
        val spent = snapshot.budgets.associateTo(mutableMapOf()) { it.category to ZERO }
        for (row in snapshot.transactions) {
            val name = row.expenseCategory ?: continue
            val total = spent[name] ?: continue
            if (row.day(zone) in start..today) spent[name] = total + row.spending
        }
        val items = snapshot.budgets.map { BudgetStatus(it, spent.getValue(it.category)) }
        return BudgetReport(start, end, immutable(items))
    }

    fun monthlyCsv(snapshot: LedgerSnapshot, month: YearMonth, zone: ZoneId): String {
        val rows = history(snapshot, HistoryQuery(month = month), zone)
        return CsvExport.monthly(month, rows, snapshot.accounts, summarize(snapshot, EXPENSE, rows), zone)
    }
}
