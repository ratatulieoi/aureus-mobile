package com.aureus.moneytracking.ui.accounts

import androidx.compose.foundation.background
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import com.aureus.moneytracking.R
import com.aureus.moneytracking.ui.settings.PreferenceGroup
import com.aureus.moneytracking.ui.settings.PreferenceHeader
import com.aureus.moneytracking.ui.settings.Destination
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.aureus.moneytracking.contract.BudgetStatus
import com.aureus.moneytracking.contract.CategoryBudget
import com.aureus.moneytracking.contract.TRANSFER_FEE_CATEGORY
import com.aureus.moneytracking.contract.TransactionType
import com.aureus.moneytracking.domain.Categories
import com.aureus.moneytracking.domain.LedgerQueries
import com.aureus.moneytracking.ui.AppActions
import com.aureus.moneytracking.ui.ScreenState
import com.aureus.moneytracking.ui.design.*
import java.math.MathContext

@Composable
fun BudgetsScreen(state: ScreenState, actions: AppActions, hidden: Boolean) {
    key(state.ready.generation) {
        var adding by rememberSaveable { mutableStateOf(false) }
        var editing by rememberSaveable { mutableStateOf<String?>(null) }
        var deleting by rememberSaveable { mutableStateOf<String?>(null) }
        var payday by rememberSaveable { mutableStateOf(false) }
        val tap = rememberTapSound()
        val snapshot = state.snapshot
        val report = remember(snapshot, state.now, state.zone) {
            LedgerQueries.budgets(snapshot, state.now, state.zone)
        }
        val available = remember(snapshot.categories, snapshot.budgets) {
            (Categories.list(snapshot.categories, TransactionType.EXPENSE) + "Langganan" + TRANSFER_FEE_CATEGORY)
                .distinct().filter { name -> snapshot.budgets.none { it.category == name } }
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerHigh).safeDrawingPadding().imePadding(),
            state = rememberLazyListState(),
            contentPadding = PaddingValues(start = PageGutter, end = PageGutter, bottom = 24.dp),
        ) {
            item {
                PreferenceHeader("Anggaran", actions::back, "Tambah anggaran".takeIf { available.isNotEmpty() },
                    if (state.busy) null else ({ tap(); adding = true }))
                PreferenceGroup {
                    Destination("Awal siklus", R.drawable.glyph_calendar, "Tanggal ${snapshot.monthStartDay}", divider = false) { tap(); payday = true }
                }
                Text("${dateLabel(report.start)} sampai ${dateLabel(report.endInclusive)}", Modifier.padding(top = 12.dp),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (report.items.isEmpty()) Text("Belum ada anggaran.", Modifier.padding(top = 12.dp),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(report.items, key = { it.budget.category }) { status ->
                BudgetRow(status, categoryArt(snapshot, status.budget.category, TransactionType.EXPENSE), hidden, state.busy) {
                    tap()
                    editing = status.budget.category
                }
            }
        }
        if (adding && available.isNotEmpty()) {
            BudgetForm(state, actions, null, available, onDismiss = { adding = false })
        }
        snapshot.budgets.firstOrNull { it.category == editing }?.let { budget ->
            key(budget.category) {
                BudgetForm(state, actions, budget, listOf(budget.category), onDismiss = { editing = null },
                    onDelete = { deleting = budget.category })
            }
        }
        if (payday) PaydayForm(state, actions, onDismiss = { payday = false })
        snapshot.budgets.firstOrNull { it.category == deleting }?.let { budget ->
            val dismiss = { if (!state.busy) deleting = null }
            AlertDialog(
                onDismissRequest = dismiss,
                title = { Text("Hapus anggaran?") },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(budget.category, style = MaterialTheme.typography.titleMedium)
                        val limit = if (hidden) "anggaran" else rupiah(budget.amount)
                        Text("Batas $limit akan dihapus. Transaksi dan riwayat pengeluaran tetap tersimpan.")
                    }
                },
                dismissButton = { MotionTextButton(onClick = { tap(); dismiss() }, enabled = !state.busy) { Text("Batal") } },
                confirmButton = {
                    MotionTextButton(
                        enabled = !state.busy,
                        onClick = {
                            val category = budget.category
                            actions.write("Anggaran dihapus", onCommitted = { deleting = null; editing = null }) { generation ->
                                deleteBudget(category, generation)
                            }
                        },
                    ) { Text("Hapus", color = MaterialTheme.colorScheme.error) }
                },
            )
        }
    }
}

@Composable
private fun BudgetRow(status: BudgetStatus, art: String, hidden: Boolean, busy: Boolean, onEdit: () -> Unit) {
    val budget = status.budget
    val remaining = budget.amount.toBigInteger() - status.spent
    val exceeded = remaining.signum() < 0
    val used = if (hidden) "Rp ••••• dari Rp •••••" else "${rupiah(status.spent)} dari ${rupiah(budget.amount)}"
    val remainderLabel = (if (exceeded) "Lewat " else "Sisa ") + if (hidden) "Rp •••••" else rupiah(remaining.abs())
    val progress = status.spent.toBigDecimal().divide(budget.amount.toBigDecimal(), MathContext.DECIMAL64).toFloat().coerceIn(0f, 1f)
    val shape = RoundedCornerShape(21.dp)
    val source = remember { MutableInteractionSource() }
    Column(Modifier.fillMaxWidth().padding(top = 12.dp).pressMotion(source, !busy).clip(shape).background(Color.White)
        .clickable(source, LocalIndication.current, enabled = !busy, role = Role.Button, onClick = onEdit).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ArtBadge(art)
            Text(budget.category, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Icon(painterResource(R.drawable.glyph_edit), "Edit anggaran ${budget.category}", Modifier.size(17.dp))
        }
        Text(used, style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().height(9.dp)
            .semantics { stateDescription = "Terpakai $used. $remainderLabel" },
            color = MaterialTheme.colorScheme.primary, trackColor = MaterialTheme.colorScheme.surfaceVariant)
        Text(remainderLabel, style = MaterialTheme.typography.titleMedium,
            color = if (exceeded) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun BudgetForm(
    state: ScreenState,
    actions: AppActions,
    original: CategoryBudget?,
    categories: List<String>,
    onDismiss: () -> Unit,
    onDelete: (() -> Unit)? = null,
) {
    val initialCategory = original?.category ?: categories.first()
    var category by rememberSaveable { mutableStateOf(initialCategory) }
    var amount by rememberSaveable { mutableStateOf(original?.amount?.toString().orEmpty()) }
    val value = moneyInput(amount)
    DraftSheet(
        title = if (original == null) "Tambah anggaran" else "Edit anggaran",
        dirty = category != initialCategory || amount != original?.amount?.toString().orEmpty(),
        busy = state.busy,
        canSave = value != null && category in categories,
        onDelete = onDelete,
        onDismiss = onDismiss,
        onSave = {
            if (value != null && category in categories) {
                val budget = CategoryBudget(category, value)
                actions.write("Anggaran disimpan", onCommitted = onDismiss) { generation -> setBudget(budget, generation) }
            }
        },
    ) {
        if (original == null) {
            SectionLabel("Kategori")
            CategoryGrid(state.snapshot, TransactionType.EXPENSE, categories, category) { if (!state.busy) category = it }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ArtBadge(categoryArt(state.snapshot, category, TransactionType.EXPENSE))
                Text(category, style = MaterialTheme.typography.titleMedium)
            }
        }
        RupiahField("Batas per siklus", amount, { amount = it }, enabled = !state.busy)
        Text(
            "Batas ini berulang setiap siklus. Tidak ada transaksi yang dibuat saat menyimpan anggaran.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun PaydayForm(state: ScreenState, actions: AppActions, onDismiss: () -> Unit) {
    val initial = state.snapshot.monthStartDay.toString()
    var raw by rememberSaveable { mutableStateOf(initial) }
    val day = raw.takeIf { it.isNotEmpty() && it.all { character -> character in '0'..'9' } }
        ?.toIntOrNull()?.takeIf { it in 1..31 }
    val focus = LocalFocusManager.current
    DraftSheet(
        title = "Awal siklus",
        dirty = raw != initial,
        busy = state.busy,
        canSave = day != null,
        onDismiss = onDismiss,
        onSave = {
            if (day != null) {
                actions.write("Tanggal mulai disimpan", onCommitted = onDismiss) { generation -> setMonthStartDay(day, generation) }
            }
        },
    ) {
        OutlinedTextField(
            value = raw,
            onValueChange = { raw = it },
            modifier = Modifier.fillMaxWidth(),
            enabled = !state.busy,
            singleLine = true,
            label = { Text("Tanggal tiap bulan") },
            supportingText = { Text(if (day == null && raw.isNotEmpty()) "Isi tanggal 1 sampai 31." else "Misalnya 25 jika gajian tanggal 25.") },
            isError = day == null && raw.isNotEmpty(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
        )
        Text(
            "Jika tanggal tidak ada, siklus dimulai pada hari terakhir bulan itu.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Text("Perubahan ini tidak mengubah tanggal transaksi atau laporan bulanan.", color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
