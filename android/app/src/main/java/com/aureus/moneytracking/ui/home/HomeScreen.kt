package com.aureus.moneytracking.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.aureus.moneytracking.contract.BudgetReport
import com.aureus.moneytracking.contract.CategorySummary
import com.aureus.moneytracking.contract.DEFAULT_ACCOUNT_ID
import com.aureus.moneytracking.contract.HistoryQuery
import com.aureus.moneytracking.contract.LedgerPeriod
import com.aureus.moneytracking.contract.LedgerSnapshot
import com.aureus.moneytracking.contract.LedgerSummary
import com.aureus.moneytracking.contract.Transaction
import com.aureus.moneytracking.contract.TransactionType
import com.aureus.moneytracking.contract.TransactionType.EXPENSE
import com.aureus.moneytracking.contract.TransactionType.INCOME
import com.aureus.moneytracking.domain.Categories
import com.aureus.moneytracking.domain.LedgerQueries
import com.aureus.moneytracking.ui.AppActions
import com.aureus.moneytracking.ui.EntryRequest
import com.aureus.moneytracking.ui.Page
import com.aureus.moneytracking.ui.ScreenState
import com.aureus.moneytracking.ui.design.InlineError
import com.aureus.moneytracking.ui.design.LedgerRow
import com.aureus.moneytracking.ui.design.MoneyText
import com.aureus.moneytracking.ui.design.PageGutter
import com.aureus.moneytracking.ui.design.ScreenHeader
import com.aureus.moneytracking.ui.design.SectionLabel
import com.aureus.moneytracking.ui.design.VoiceButton
import com.aureus.moneytracking.ui.design.categoryIcon
import com.aureus.moneytracking.ui.design.dateLabel
import com.aureus.moneytracking.ui.updates.UpdateNotice
import com.aureus.moneytracking.ui.settings.BackupPage
import java.math.BigInteger
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal class HomeData(
    val summary: LedgerSummary,
    val categories: List<CategorySummary>,
    val budgets: BudgetReport,
    val recent: List<Transaction>,
)

internal fun homeData(
    snapshot: LedgerSnapshot,
    type: TransactionType,
    period: LedgerPeriod,
    now: Instant,
    zone: ZoneId,
): HomeData {
    val summary = LedgerQueries.summary(snapshot, type, period, now, zone)
    val available = Categories.list(snapshot.categories, type).toSet()
    return HomeData(
        summary,
        // Historic and system categories still count in totals, but cannot start a manual entry.
        summary.categories.filter { it.name in available },
        LedgerQueries.budgets(snapshot, now, zone),
        LedgerQueries.history(snapshot, HistoryQuery(), zone).take(3),
    )
}

@Composable
fun HomeScreen(state: ScreenState, actions: AppActions, bottomPadding: Dp) {
    var backupOpen by rememberSaveable(state.ready.generation) { mutableStateOf(false) }
    if (backupOpen) {
        BackupPage(state.ready, actions, state.busy, onBack = { backupOpen = false })
        return
    }
    val fresh = remember(state.snapshot) {
        val snapshot = state.snapshot
        snapshot.transactions.isEmpty() && snapshot.subscriptions.isEmpty() &&
            snapshot.templates.isEmpty() && snapshot.budgets.isEmpty() && snapshot.notifications.isEmpty() &&
            !snapshot.notificationPreferences.enabled && snapshot.monthStartDay == 1 &&
            snapshot.categories == Categories.defaults() &&
            snapshot.accounts.singleOrNull()?.let {
                it.id == DEFAULT_ACCOUNT_ID && it.name == "Utama" && it.openingBalance == 0L
            } == true
    }
    var expanded by rememberSaveable(state.activeType) { mutableStateOf(false) }
    var voicePicker by rememberSaveable(state.ready.generation, state.activeType) { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    val result = remember(state.snapshot, state.activeType, state.period, state.today, state.zone, attempt) {
        mutableStateOf<Result<HomeData>?>(null)
    }
    LaunchedEffect(result) {
        result.value = try {
            Result.success(withContext(Dispatchers.Default) {
                homeData(state.snapshot, state.activeType, state.period, state.now, state.zone)
            })
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            Result.failure(IllegalStateException())
        }
    }
    val loaded = result.value
    val data = loaded?.getOrNull()
    val position = rememberLazyListState()
    val pendingPosition = rememberLazyListState()
    LazyColumn(
        state = if (data == null) pendingPosition else position,
        modifier = Modifier.fillMaxSize().windowInsetsPadding(
            WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
        ),
        contentPadding = PaddingValues(start = PageGutter, end = PageGutter, bottom = bottomPadding + 16.dp),
    ) {
        item(key = "header") {
            Column {
                ScreenHeader("Aureus", showLogo = true) {
                    IconButton(onClick = { actions.open(Page.SETTINGS) }) {
                        Icon(Icons.Outlined.Settings, contentDescription = "Pengaturan")
                    }
                }
                HomePeriodControl(state.period, state.today, actions::setPeriod)
                UpdateNotice(state.update)
            }
        }
        if (data == null) {
            item(key = "loading") {
                if (loaded == null) {
                    LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 20.dp))
                } else {
                    InlineError("Beranda tidak dapat ditampilkan.", Modifier.padding(top = 20.dp)) { attempt++ }
                }
            }
        } else {
            item(key = "totals") {
                Column {
                    HomeTotal("Pengeluaran", data.summary.expense.negate(), state.activeType == EXPENSE, false) {
                        actions.setActiveType(EXPENSE)
                    }
                    HomeTotal("Pemasukan", data.summary.income, state.activeType == INCOME, true) {
                        actions.setActiveType(INCOME)
                    }
                }
            }
            item(key = "categories") {
                Column {
                    Row(
                        Modifier.fillMaxWidth().padding(top = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SectionLabel(
                            when (state.activeType) {
                                INCOME -> "Catat pemasukan"
                                EXPENSE -> "Catat pengeluaran"
                                else -> "Catat transfer"
                            },
                            Modifier.weight(1f),
                        )
                        VoiceButton(onClick = { voicePicker = true }, enabled = data.categories.isNotEmpty())
                    }
                    Text(
                        if (state.snapshot.transactions.isEmpty()) "Belum ada transaksi. Pilih kategori di bawah."
                        else "Ketuk untuk mencatat. Tahan untuk suara.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                }
            }
            if (data.categories.isEmpty()) item(key = "no-categories") {
                Column {
                    Text("Belum ada kategori", style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = { actions.open(Page.CATEGORIES) }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text("Kelola kategori")
                    }
                }
            }
            items(if (expanded) data.categories else data.categories.take(5), key = { "category:${it.name}" }) { category ->
                LedgerRow(
                    category.name,
                    subtitle = if (category.count > 0) "${category.count} transaksi" else null,
                    icon = categoryIcon(category.name),
                    onClick = { actions.entry(EntryRequest.New(state.activeType, category.name)) },
                    onLongClick = { actions.entry(EntryRequest.New(state.activeType, category.name, voice = true)) },
                    longClickLabel = "Catat ${category.name} dengan suara",
                ) {
                    HomeAmount(state.activeType, category.amount)
                }
            }
            if (data.categories.size > 5) item(key = "expand-categories") {
                TextButton(
                    onClick = { expanded = !expanded },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Text(if (expanded) "Tampilkan lebih sedikit" else "Lihat semua kategori")
                    Icon(if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null)
                }
            }
            if (data.budgets.items.isNotEmpty() || state.snapshot.monthStartDay != 1) item(key = "budget-period") {
                HomeBudget(data.budgets) { actions.open(Page.BUDGETS) }
            }
            if (state.snapshot.templates.isNotEmpty()) {
                item(key = "favorites") { SectionLabel("Favorit", Modifier.padding(top = 20.dp, bottom = 8.dp)) }
                items(state.snapshot.templates, key = { "favorite:${it.id}" }) { template ->
                    HomeFavorite(template, state.busy, actions)
                }
            }
            if (fresh) item(key = "restore-backup") {
                TextButton(
                    onClick = { backupOpen = true },
                    modifier = Modifier.padding(top = 12.dp).heightIn(min = 48.dp),
                ) { Text("Pulihkan cadangan") }
            }
            if (data.recent.isNotEmpty()) item(key = "recent-heading") {
                Row(
                    Modifier.fillMaxWidth().padding(top = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SectionLabel("Transaksi terbaru", Modifier.weight(1f))
                    TextButton(onClick = { actions.showHistory(HistoryQuery()) }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text("Lihat semua")
                    }
                }
            }
            items(data.recent, key = { "recent:${it.id}" }) { transaction ->
                HomeRecent(transaction, state.zone, state.busy, actions)
            }
            item(key = "accounts-and-budgets") {
                Column(Modifier.padding(top = 20.dp)) {
                    LedgerRow(
                        "Akun",
                        subtitle = "${state.snapshot.accounts.size} akun",
                        icon = Icons.Outlined.AccountBalanceWallet,
                        onClick = { actions.open(Page.ACCOUNTS) },
                    ) { Icon(Icons.Outlined.ChevronRight, null) }
                    LedgerRow(
                        "Anggaran",
                        subtitle = "Batas kategori dan tanggal gajian",
                        onClick = { actions.open(Page.BUDGETS) },
                    ) { Icon(Icons.Outlined.ChevronRight, null) }
                }
            }
        }
    }
    if (voicePicker && data != null) {
        AlertDialog(
            onDismissRequest = { voicePicker = false },
            title = { Text("Catat dengan suara") },
            text = {
                LazyColumn {
                    items(data.categories, key = { it.name }) { category ->
                        LedgerRow(category.name, icon = categoryIcon(category.name), onClick = {
                            voicePicker = false
                            actions.entry(EntryRequest.New(state.activeType, category.name, voice = true))
                        })
                    }
                }
            },
            confirmButton = { TextButton(onClick = { voicePicker = false }) { Text("Batal") } },
        )
    }
}

@Composable
private fun HomeTotal(label: String, amount: BigInteger, active: Boolean, income: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    LedgerRow(
        label,
        modifier = Modifier.semantics { selected = active }
            .background(if (active) colors.surfaceContainerHigh else Color.Transparent)
            .padding(horizontal = 8.dp),
        onClick = onClick,
    ) {
        MoneyText(
            amount,
            signed = income,
            style = if (active) MaterialTheme.typography.headlineLarge else MaterialTheme.typography.titleLarge,
            color = if (income) colors.tertiary else colors.onSurface,
        )
    }
}

@Composable
private fun HomeBudget(report: BudgetReport, onClick: () -> Unit) {
    Column(Modifier.padding(top = 20.dp)) {
        SectionLabel("Periode anggaran")
        Text(
            "${dateLabel(report.start)} sampai ${dateLabel(report.endInclusive)}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
        if (report.items.isEmpty()) {
            TextButton(onClick = onClick, modifier = Modifier.heightIn(min = 48.dp)) { Text("Atur anggaran") }
        } else {
            val remaining = report.items.fold(BigInteger.ZERO) { total, item ->
                total + item.budget.amount.toBigInteger() - item.spent
            }
            LedgerRow("Sisa anggaran", subtitle = "${report.items.size} kategori sampai hari ini", onClick = onClick) {
                MoneyText(remaining, color = if (remaining.signum() < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}
