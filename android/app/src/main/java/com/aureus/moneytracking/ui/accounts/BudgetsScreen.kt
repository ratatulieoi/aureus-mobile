package com.aureus.moneytracking.ui.accounts

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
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
fun BudgetsScreen(state: ScreenState, actions: AppActions) {
    key(state.ready.generation) {
        var adding by rememberSaveable { mutableStateOf(false) }
        var editing by rememberSaveable { mutableStateOf<String?>(null) }
        var deleting by rememberSaveable { mutableStateOf<String?>(null) }
        var payday by rememberSaveable { mutableStateOf(false) }
        val snapshot = state.snapshot
        val report = remember(snapshot, state.now, state.zone) {
            LedgerQueries.budgets(snapshot, state.now, state.zone)
        }
        val available = remember(snapshot.categories, snapshot.budgets) {
            (Categories.list(snapshot.categories, TransactionType.EXPENSE) + "Langganan" + TRANSFER_FEE_CATEGORY)
                .distinct().filter { name -> snapshot.budgets.none { it.category == name } }
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize().safeDrawingPadding().imePadding(),
            state = rememberLazyListState(),
            contentPadding = PaddingValues(start = PageGutter, end = PageGutter, bottom = 24.dp),
        ) {
            item {
                ScreenHeader("Anggaran", onBack = actions::back)
                LedgerRow("Awal siklus", subtitle = "Tanggal ${snapshot.monthStartDay}", art = "svc-cycle", onClick = { payday = true })
                Text(
                    "${dateLabel(report.start)} sampai ${dateLabel(report.endInclusive)}",
                    modifier = Modifier.padding(vertical = 8.dp),
                    style = MaterialTheme.typography.bodyLarge,
                )
                PrimaryButton(
                    "Tambah anggaran",
                    { adding = true },
                    Modifier.padding(vertical = 12.dp),
                    enabled = !state.busy && available.isNotEmpty(),
                )
                if (report.items.isEmpty()) {
                    Text(
                        "Belum ada anggaran.",
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(vertical = 12.dp),
                    )
                } else if (available.isEmpty()) {
                    Text("Semua kategori sudah punya anggaran.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            items(report.items, key = { it.budget.category }) { status ->
                BudgetRow(status, categoryArt(snapshot, status.budget.category, TransactionType.EXPENSE), state.busy, onEdit = { editing = status.budget.category }, onDelete = { deleting = status.budget.category })
            }
        }
        if (adding && available.isNotEmpty()) {
            BudgetForm(state, actions, null, available, onDismiss = { adding = false })
        }
        snapshot.budgets.firstOrNull { it.category == editing }?.let { budget ->
            key(budget.category) { BudgetForm(state, actions, budget, listOf(budget.category), onDismiss = { editing = null }) }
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
                        Text("Batas ${rupiah(budget.amount)} akan dihapus. Transaksi dan riwayat pengeluaran tetap tersimpan.")
                    }
                },
                dismissButton = { TextButton(onClick = dismiss, enabled = !state.busy) { Text("Batal") } },
                confirmButton = {
                    TextButton(
                        enabled = !state.busy,
                        onClick = {
                            val category = budget.category
                            actions.write("Anggaran dihapus", onCommitted = { deleting = null }) { generation ->
                                deleteBudget(category, generation)
                            }
                        },
                    ) { Text("Hapus", color = MaterialTheme.colorScheme.error) }
                },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BudgetRow(status: BudgetStatus, art: String, busy: Boolean, onEdit: () -> Unit, onDelete: () -> Unit) {
    val budget = status.budget
    val remaining = budget.amount.toBigInteger() - status.spent
    val exceeded = remaining.signum() < 0
    val remainderLabel = if (exceeded) "Terlampaui ${rupiah(remaining.abs())}" else "Sisa ${rupiah(remaining)}"
    val progress = status.spent.toBigDecimal().divide(budget.amount.toBigDecimal(), MathContext.DECIMAL64).toFloat().coerceIn(0f, 1f)
    LedgerRow(budget.category, subtitle = "Batas ${rupiah(budget.amount)}", art = art, onClick = onEdit)
    Text("Terpakai ${rupiah(status.spent)}", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 12.dp))
    Text(
        remainderLabel,
        style = MaterialTheme.typography.titleMedium,
        color = if (exceeded) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(vertical = 8.dp),
    )
    LinearProgressIndicator(
        progress = { progress },
        modifier = Modifier.fillMaxWidth().semantics {
            stateDescription = "Terpakai ${rupiah(status.spent)} dari ${rupiah(budget.amount)}. $remainderLabel"
        },
        color = if (exceeded) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
    )
    FlowRow(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(
            onClick = onEdit,
            enabled = !busy,
            modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Edit anggaran ${budget.category}" },
        ) { Text("Edit") }
        TextButton(
            onClick = onDelete,
            enabled = !busy,
            modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Hapus anggaran ${budget.category}" },
        ) { Text("Hapus", color = MaterialTheme.colorScheme.error) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BudgetForm(
    state: ScreenState,
    actions: AppActions,
    original: CategoryBudget?,
    categories: List<String>,
    onDismiss: () -> Unit,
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
        onDismiss = onDismiss,
        onSave = {
            if (value != null && category in categories) {
                val budget = CategoryBudget(category, value)
                actions.write("Anggaran disimpan", onCommitted = onDismiss) { generation -> setBudget(budget, generation) }
            }
        },
    ) {
        SectionLabel("Kategori pengeluaran")
        if (original == null) {
            CategoryGrid(state.snapshot, TransactionType.EXPENSE, categories, category) { if (!state.busy) category = it }
        } else {
            Text(category, style = MaterialTheme.typography.titleMedium)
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
        title = "Tanggal mulai anggaran",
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
            label = { Text("Tanggal mulai tiap bulan") },
            supportingText = { Text(if (day == null && raw.isNotEmpty()) "Isi tanggal 1 sampai 31." else "Misalnya 25 jika gajian tanggal 25.") },
            isError = day == null && raw.isNotEmpty(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
        )
        Text(
            "Berlaku untuk semua anggaran. Jika tanggalnya tidak ada dalam suatu bulan, siklus mulai pada hari terakhir bulan itu.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Text("Perubahan ini tidak mengubah tanggal transaksi atau laporan bulanan.", color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
