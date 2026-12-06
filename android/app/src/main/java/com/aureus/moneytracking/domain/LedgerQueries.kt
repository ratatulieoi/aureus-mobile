package com.aureus.moneytracking.domain

import com.aureus.moneytracking.contract.*
import java.math.BigInteger
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId

object LedgerQueries {
    fun summary(snapshot: LedgerSnapshot, type: TransactionType, period: LedgerPeriod, now: Instant, zone: ZoneId): LedgerSummary {
        val today = now.atZone(zone).toLocalDate()
        val start = if (period is LedgerPeriod.Rolling) {
            require(period.days in setOf(1, 7, 14, 30, 90, 180, 365)) { "Periode tidak valid" }
            today.minusDays(period.days.toLong() - 1)
        } else null
        val filtered = snapshot.transactions.filter {
            val day = it.date.atZone(zone).toLocalDate()
            when (period) {
                LedgerPeriod.AllThroughToday -> day <= today
                is LedgerPeriod.Rolling -> day >= start!! && day <= today
                is LedgerPeriod.Month -> YearMonth.from(day) == period.value
            }
        }
        fun total(kind: TransactionType) = filtered.asSequence().filter { it.type == kind }.fold(BigInteger.ZERO) { sum, it -> sum + BigInteger.valueOf(it.amount) }
        val names = Categories.list(snapshot.categories, type)
        val lifetime = snapshot.transactions.filter { it.type == type }.groupingBy { it.category }.eachCount()
        val amounts = mutableMapOf<String, BigInteger>()
        val counts = mutableMapOf<String, Long>()
        filtered.filter { it.type == type }.forEach {
            amounts[it.category] = (amounts[it.category] ?: BigInteger.ZERO) + BigInteger.valueOf(it.amount)
            counts[it.category] = (counts[it.category] ?: 0) + 1
        }
        val categories = names.sortedByDescending { lifetime[it] ?: 0 }.map { CategorySummary(it, amounts[it] ?: BigInteger.ZERO, counts[it] ?: 0) }
        return LedgerSummary(total(TransactionType.INCOME), total(TransactionType.EXPENSE), immutable(categories))
    }

    fun history(snapshot: LedgerSnapshot, query: HistoryQuery, zone: ZoneId): List<Transaction> {
        val search = query.text.jsTrim().folded()
        return immutable(snapshot.transactions.filter {
            (query.month == null || YearMonth.from(it.date.atZone(zone)) == query.month) &&
                (query.type == null || it.type == query.type) && (query.category == null || it.category == query.category) &&
                (search.isEmpty() || it.description.folded().contains(search) || it.category.folded().contains(search))
        }.sortedByDescending { it.date })
    }

    fun recent(snapshot: LedgerSnapshot, type: TransactionType, category: String): List<Transaction> {
        if (category == "Langganan") return emptyList()
        return immutable(snapshot.transactions.filter { it.type == type && it.category == category }
            .sortedByDescending { it.date }.distinctBy { it.amount to it.description.jsTrim().folded() }.take(10))
    }
}
