package com.aureus.moneytracking.ui

import com.aureus.moneytracking.contract.HistoryQuery
import com.aureus.moneytracking.contract.LedgerPeriod
import com.aureus.moneytracking.contract.TransactionType
import com.aureus.moneytracking.ui.dock.DockTab
import java.io.Serializable
import java.time.YearMonth

/** Only destinations, keys and filters go in saved state. Never persist a ledger or an import preview. */
internal data class Destination(
    val key: Long,
    val page: Page? = null,
    val entry: EntryRequest? = null,
    val history: Boolean = false,
) : Serializable

internal data class Navigation(
    val generation: String,
    val tab: DockTab = DockTab.HOME,
    val stack: List<Destination> = emptyList(),
    val sequence: Long = 0,
    val activeType: TransactionType = TransactionType.EXPENSE,
    private val days: Int = -1,
    private val homeMonth: YearMonth? = null,
    private val selectedMonth: YearMonth? = null,
    private val allMonths: Boolean = false,
    private val type: TransactionType? = null,
    private val category: String? = null,
    private val categories: Set<String> = emptySet(),
    private val text: String = "",
    private val accountId: String? = null,
) : Serializable {
    val period: LedgerPeriod get() = when {
        homeMonth != null -> LedgerPeriod.Month(homeMonth)
        days < 0 -> LedgerPeriod.Month(YearMonth.now())
        days == 0 -> LedgerPeriod.AllThroughToday
        else -> LedgerPeriod.Rolling(days)
    }
    val current get() = stack.lastOrNull()
    val visibleTab get() = if (current?.history == true) DockTab.HISTORY else tab
    val screenKey get() = current?.key?.toString() ?: tab.name
    val canGoBack get() = stack.isNotEmpty() || tab != DockTab.HOME

    fun reportMonth(currentMonth: YearMonth) = selectedMonth ?: currentMonth
    fun history(currentMonth: YearMonth) = HistoryQuery(
        if (allMonths) null else reportMonth(currentMonth), type, category, text, accountId, categories,
    )

    fun period(value: LedgerPeriod) = when (value) {
        LedgerPeriod.AllThroughToday -> copy(days = 0, homeMonth = null)
        is LedgerPeriod.Rolling -> copy(days = value.days, homeMonth = null)
        is LedgerPeriod.Month -> copy(days = -1, homeMonth = value.value.takeUnless { it == YearMonth.now() })
    }

    fun report(month: YearMonth) = copy(selectedMonth = month, allMonths = false)

    fun filter(query: HistoryQuery, currentMonth: YearMonth) = copy(
        selectedMonth = if (query.month == null || query.month == history(currentMonth).month) selectedMonth else query.month,
        allMonths = query.month == null,
        type = query.type, category = query.category, categories = query.categories.toSet(), text = query.text, accountId = query.accountId,
    )

    fun select(value: DockTab) = if (value == visibleTab) this else copy(tab = value, stack = emptyList())
    fun back() = if (stack.isEmpty()) select(DockTab.HOME) else copy(stack = stack.dropLast(1))
    fun open(page: Page) = push(Destination(sequence + 1, page = page))
    fun entry(request: EntryRequest) = push(Destination(sequence + 1, entry = request))
    fun drill(query: HistoryQuery, currentMonth: YearMonth) = filter(query, currentMonth)
        .push(Destination(sequence + 1, history = true))

    private fun push(destination: Destination) = copy(stack = stack + destination, sequence = destination.key)
}
