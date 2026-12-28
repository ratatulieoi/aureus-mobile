package com.aureus.moneytracking.ui

import com.aureus.moneytracking.contract.DEFAULT_ACCOUNT_ID
import com.aureus.moneytracking.contract.HistoryQuery
import com.aureus.moneytracking.contract.LedgerPeriod
import com.aureus.moneytracking.contract.LedgerRepository
import com.aureus.moneytracking.contract.LedgerSnapshot
import com.aureus.moneytracking.contract.LedgerState
import com.aureus.moneytracking.contract.ThemeMode
import com.aureus.moneytracking.contract.TransactionType
import com.aureus.moneytracking.contract.WriteResult
import com.aureus.moneytracking.storage.RestoreReview
import com.aureus.moneytracking.update.UpdateState
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/** All visible totals and rows use the same verified snapshot and local date. */
data class ScreenState(
    val ready: LedgerState.Ready,
    val now: Instant,
    val zone: ZoneId,
    val activeType: TransactionType,
    val period: LedgerPeriod,
    val history: HistoryQuery,
    val reportMonth: YearMonth,
    val update: UpdateState,
    val busy: Boolean,
    val blockedSubscriptionIds: List<String>,
    val showStreak: Boolean,
    val automaticTheme: Boolean,
    val savingTheme: Boolean,
) {
    val snapshot: LedgerSnapshot get() = ready.snapshot
    val today: LocalDate = now.atZone(zone).toLocalDate()
}

enum class Page { SETTINGS, CATEGORIES, UNCATEGORIZED, ACCOUNTS, BUDGETS, STORAGE, UPDATES, ABOUT, FAVORITES }

sealed interface EntryRequest : java.io.Serializable {
    data class New(
        val type: TransactionType = TransactionType.EXPENSE,
        val category: String? = null,
        val accountId: String = DEFAULT_ACCOUNT_ID,
        val voice: Boolean = false,
    ) : EntryRequest

    data class Edit(val id: String) : EntryRequest
    data class Favorite(val id: String) : EntryRequest
}

interface AppActions {
    fun back()
    fun closeSavedTransaction()
    fun open(page: Page)
    fun entry(request: EntryRequest)
    fun showHistory(query: HistoryQuery)
    fun setHistory(query: HistoryQuery)
    fun setReportMonth(month: YearMonth)
    fun setPeriod(period: LedgerPeriod)
    fun setShowStreak(value: Boolean)
    fun setTheme(value: ThemeMode)
    fun setAutomaticTheme(enabled: Boolean)
    fun setActiveType(type: TransactionType)

    /** The shell binds the displayed generation, reports errors and calls onCommitted on the main thread. */
    fun write(
        success: String,
        onCommitted: () -> Unit = {},
        transactionSave: Boolean = false,
        change: suspend LedgerRepository.(generation: String) -> WriteResult,
    )

    fun restore(review: RestoreReview)
    fun retry()
}
