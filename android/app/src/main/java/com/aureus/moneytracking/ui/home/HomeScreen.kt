package com.aureus.moneytracking.ui.home

import androidx.compose.ui.res.painterResource
import com.aureus.moneytracking.R

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.aureus.moneytracking.contract.*
import com.aureus.moneytracking.contract.TransactionType.*
import com.aureus.moneytracking.domain.Categories
import com.aureus.moneytracking.domain.LedgerQueries
import com.aureus.moneytracking.ui.AppActions
import com.aureus.moneytracking.ui.Page
import com.aureus.moneytracking.ui.ScreenState
import com.aureus.moneytracking.ui.design.*
import java.math.BigInteger
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal class HomeData(
    val summary: LedgerSummary,
    val categories: List<CategorySummary>,
    val budgets: BudgetReport,
    val todayRows: List<Transaction>,
    val dayNet: BigInteger,
    val spending: List<BigInteger>,
    val records: Map<LocalDate, Int>,
    val uncategorized: Int,
) {
    val recent get() = todayRows.take(3)
}

internal fun homeData(
    snapshot: LedgerSnapshot,
    type: TransactionType,
    period: LedgerPeriod,
    now: Instant,
    zone: ZoneId,
): HomeData {
    val summary = LedgerQueries.summary(snapshot, type, period, now, zone)
    val available = Categories.list(snapshot.categories, type).toSet()
    val today = now.atZone(zone).toLocalDate()
    val monday = today.minusDays(today.dayOfWeek.value - 1L)
    val spending = MutableList(7) { BigInteger.ZERO }
    val records = mutableMapOf<LocalDate, Int>()
    val rows = mutableListOf<Transaction>()
    var income = BigInteger.ZERO
    var uncategorized = 0
    for (row in snapshot.transactions) {
        if (row.category == null) uncategorized++
        // Recording activity follows the day of entry, not the date on the receipt.
        if (row.type != TRANSFER) row.recordedOn?.let { records[it] = records.getOrDefault(it, 0) + 1 }
        val day = row.date.atZone(zone).toLocalDate()
        if (day !in monday..today) continue
        if (day == today) {
            rows += row
            if (row.type == INCOME) income += row.amount.toBigInteger()
        }
        val index = day.dayOfWeek.value - 1
        spending[index] += when (row.type) {
            EXPENSE -> row.amount.toBigInteger()
            TRANSFER -> row.fee.toBigInteger()
            INCOME -> BigInteger.ZERO
        }
    }
    return HomeData(
        summary, summary.categories.filter { it.name in available }, LedgerQueries.budgets(snapshot, now, zone),
        rows.sortedByDescending { it.date }, income - spending[today.dayOfWeek.value - 1], spending, records, uncategorized,
    )
}

internal val SkyInk = Color(0xFF132D40)
internal val SkyBlue = Color(0xFF8FC9FC)
internal val HomePaper: Color
    @Composable get() = MaterialTheme.colorScheme.surface

@Composable
internal fun HomeScreen(
    state: ScreenState, actions: AppActions, bottomPadding: Dp, hidden: Boolean,
    result: MutableState<Result<HomeData>?>, onHide: () -> Unit,
) {
    val snapshot = state.snapshot
    val seed = rememberSaveable { Random.nextInt() }
    var picker by rememberSaveable(state.ready.generation) { mutableStateOf(false) }
    var voice by rememberSaveable { mutableStateOf(false) }
    var detailId by rememberSaveable(state.ready.generation) { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(result, attempt) {
        if (result.value?.isSuccess == true) return@LaunchedEffect
        result.value = try {
            Result.success(withContext(Dispatchers.Default) {
                homeData(snapshot, EXPENSE, state.period, state.now, state.zone)
            })
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            Result.failure(IllegalStateException())
        }
    }
    val loaded = result.value
    // Keep the previous period and its numbers together until the new summary
    // arrives. Replacing the list with a spinner would reset the digit animation.
    var previous by remember(snapshot, state.today, state.zone) { mutableStateOf<Pair<LedgerPeriod, HomeData>?>(null) }
    val current = loaded?.getOrNull()
    if (current != null) SideEffect { previous = state.period to current }
    val pending = previous.takeIf { loaded == null }
    val data = current ?: pending?.second
    val position = rememberLazyListState()
    val background = MaterialTheme.colorScheme.surfaceContainerHigh
    val tap = rememberTapSound()
    val history = { actions.showHistory(HistoryQuery()) }
    val pick: (TransactionType, Boolean) -> Unit = { type, mic ->
        if (!picker) tap()
        actions.setActiveType(if (type == INCOME) INCOME else EXPENSE)
        voice = mic
        picker = true
    }
    if (data == null) {
        Column(Modifier.fillMaxSize().background(background).safeDrawingPadding()) {
            if (loaded == null) LinearProgressIndicator(Modifier.fillMaxWidth())
            else InlineError("Beranda tidak dapat ditampilkan.", Modifier.padding(PageGutter)) { attempt++ }
        }
        return
    }
    LazyColumn(
        state = position,
        modifier = Modifier.fillMaxSize().testTag("home.list").background(background).windowInsetsPadding(
            WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal),
        ),
        contentPadding = PaddingValues(bottom = bottomPadding + 16.dp),
    ) {
        item(key = "sky") {
            HomeSky(if (pending == null) state else state.copy(period = pending.first), actions, data, seed, hidden, onHide)
        }
        item(key = "shortcuts") {
            Column(Modifier.fillMaxWidth().background(HomePaper, RoundedCornerShape(bottomStart = 27.dp, bottomEnd = 27.dp))) {
                FlowCards(data.summary, hidden) { pick(it, false) }
                QuickEntries(snapshot, actions, hidden, { pick(state.activeType, it) }, { actions.open(Page.FAVORITES) }, history)
            }
        }
        item(key = "recent-heading") { RecentHeading(state.today, data, hidden, history) }
        itemsIndexed(data.todayRows, key = { _, row -> "today:${row.id}" }) { index, row ->
            HomeRecent(snapshot, row, hidden, index == 0, index == data.todayRows.lastIndex) { tap(); detailId = row.id }
        }
        item(key = "accounts-and-budgets") { HomeLinks(state, actions, data.budgets, hidden) }
    }
    if (picker) CategoryPicker(state, actions, voice, { voice = !voice }) { picker = false }
    detailId?.let { id ->
        data.todayRows.find { it.id == id }?.let { row ->
            TransactionDetails(state, actions, row, hidden = hidden) { detailId = null }
        }
    }
}

@Composable
private fun HomeLinks(state: ScreenState, actions: AppActions, report: BudgetReport, hidden: Boolean) {
    Column(Modifier.padding(horizontal = PageGutter).padding(top = 17.dp)
        .background(MaterialTheme.colorScheme.surfaceContainerLowest, RoundedCornerShape(21.dp))
        .padding(horizontal = 16.dp, vertical = 5.dp)) {
        if (state.update.available != null) {
            HomeLink(R.drawable.glyph_download, "Pembaruan tersedia") { actions.open(Page.UPDATES) }
            HorizontalDivider()
        }
        HomeLink(R.drawable.awan_account_wallet, "Akun", "${state.snapshot.accounts.size} akun") { actions.open(Page.ACCOUNTS) }
        val remaining = report.items.fold(BigInteger.ZERO) { total, item -> total + item.budget.amount.toBigInteger() - item.spent }
        val status = if (report.items.isEmpty()) "Atur" else {
            (if (remaining.signum() < 0) "Lewat " else "Sisa ") + if (hidden) "••••••" else rupiah(remaining.abs())
        }
        HorizontalDivider()
        HomeLink(R.drawable.glyph_budget, "Anggaran", status,
            "${report.start.format(ShortDate)} – ${report.endInclusive.format(ShortDate)}") { actions.open(Page.BUDGETS) }
    }
}

@Composable
private fun HomeLink(icon: Int, title: String, value: String = "", subtitle: String? = null, open: () -> Unit) {
    Row(Modifier.fillMaxWidth().motionClick(role = null, onClick = open).heightIn(min = 52.dp).padding(vertical = 6.dp),
        Arrangement.spacedBy(11.dp), Alignment.CenterVertically) {
        Icon(painterResource(icon), null, Modifier.size(20.dp),
            tint = if (icon == R.drawable.awan_account_wallet) Color.Unspecified else SkyInk)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.labelLarge)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (value.isNotEmpty()) RollingText(value, Modifier.widthIn(max = 142.dp), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Icon(painterResource(R.drawable.glyph_right), null, Modifier.size(16.dp))
    }
}
