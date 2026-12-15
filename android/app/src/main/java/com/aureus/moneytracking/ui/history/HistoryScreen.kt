package com.aureus.moneytracking.ui.history

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.aureus.moneytracking.contract.HistoryQuery
import com.aureus.moneytracking.contract.Transaction
import com.aureus.moneytracking.contract.TransactionType
import com.aureus.moneytracking.contract.TransactionType.*
import com.aureus.moneytracking.ui.AppActions
import com.aureus.moneytracking.ui.EntryRequest
import com.aureus.moneytracking.ui.ScreenState
import com.aureus.moneytracking.ui.design.*
import java.time.YearMonth
import java.time.LocalDate
import java.time.format.TextStyle
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun HistoryScreen(state: ScreenState, actions: AppActions, bottomPadding: Dp) {
    val query = state.history
    val focus = LocalFocusManager.current
    var selected by rememberSaveable(state.ready.generation) { mutableStateOf<String?>(null) }
    LedgerList(
        state, query, bottomPadding, background = MaterialTheme.colorScheme.surfaceContainerHigh,
        load = { historyView(state.snapshot, query, state.now, state.zone) },
        header = { data -> HistoryControls(state, actions, data) },
    ) { data ->
        if (data.count == 0) item(key = "header:empty") {
            Column(Modifier.padding(top = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (state.snapshot.transactions.isEmpty()) {
                    SectionLabel("Belum ada transaksi")
                    Text("Ketuk + untuk mencatat transaksi pertama.")
                } else {
                    SectionLabel("Tidak ada transaksi yang cocok")
                    Text("Coba kata lain atau ubah filter.")
                    TextButton(onClick = { focus.clearFocus(); actions.setHistory(HistoryQuery()) }) {
                        Text("Lihat semua transaksi")
                    }
                }
            }
        }
        items(data.lines, key = { it.key }, contentType = { it is HistoryLine.Day }) { line ->
            when (line) {
                is HistoryLine.Day -> DayHeading(line, state.today)
                is HistoryLine.Entry -> {
                    val row = line.row
                    val accounts = row.accountLabel(data.accounts)
                    LedgerRow(
                        title = row.description.ifBlank { row.category },
                        subtitle = "${row.type.label} · ${row.category} · ${row.date.atZone(state.zone).format(timeFormat)} · $accounts",
                        art = categoryArt(state.snapshot, row.category, row.type),
                        onClick = { focus.clearFocus(); selected = row.id },
                    ) { TransactionAmount(row) }
                }
            }
        }
    }
    SelectedTransaction(state, actions, selected) { selected = null }
}

internal val TransactionType.label: String
    get() = when (this) {
        INCOME -> "Pemasukan"
        EXPENSE -> "Pengeluaran"
        TRANSFER -> "Transfer"
    }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HistoryControls(state: ScreenState, actions: AppActions, data: HistoryView?) {
    val query = state.history
    val focus = LocalFocusManager.current
    var filtering by rememberSaveable { mutableStateOf(false) }
    val categories = query.selectedCategories
    val active = categories.size + listOfNotNull(query.type, query.accountId).size
    fun apply(next: HistoryQuery) {
        focus.clearFocus()
        filtering = false
        actions.setHistory(next)
    }
    Column {
        ScreenHeader("Riwayat") {
            if (query != HistoryQuery()) TextButton(onClick = { apply(HistoryQuery()) }) { Text("Atur ulang") }
        }
        MonthControl(query.month, YearMonth.from(state.today),
            onMonth = { apply(query.copy(month = it)) }, onAll = { apply(query.copy(month = null)) })
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(9.dp), Alignment.CenterVertically) {
            TextField(
                value = query.text,
                onValueChange = { actions.setHistory(query.copy(text = it)) },
                modifier = Modifier.weight(1f).testTag("history.search"),
                singleLine = true,
                shape = MaterialTheme.shapes.medium,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.White, unfocusedContainerColor = Color.White,
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                ),
                label = { Text("Cari transaksi") },
                leadingIcon = { Icon(Icons.Outlined.Search, null) },
                trailingIcon = if (query.text.isEmpty()) null else ({
                    IconButton(onClick = { actions.setHistory(query.copy(text = "")) }) {
                        Icon(Icons.Outlined.Close, "Hapus pencarian")
                    }
                }),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
            )
            Button(
                onClick = { focus.clearFocus(); filtering = true },
                shape = MaterialTheme.shapes.medium, modifier = Modifier.heightIn(min = 48.dp),
                contentPadding = PaddingValues(horizontal = 12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (active == 0) Color(0xFFCFE7FC) else Ink,
                    contentColor = if (active == 0) Ink else Color.White,
                ),
            ) {
                Icon(Icons.Outlined.Tune, null, Modifier.size(18.dp))
                Text("Filter", Modifier.padding(start = 6.dp))
                if (active > 0) Text(active.toString(), Modifier.padding(start = 5.dp)
                    .background(Color(0xFFE4E997), MaterialTheme.shapes.small).padding(horizontal = 6.dp), color = Ink)
            }
        }
        if (active > 0) FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            query.type?.let { FilterToken(it.label) { apply(query.copy(type = null)) } }
            query.accountId?.let { id ->
                val name = state.snapshot.accounts.firstOrNull { it.id == id }?.name ?: id
                FilterToken("Akun · $name") { apply(query.copy(accountId = null)) }
            }
            for (name in categories) FilterToken("Kategori · $name") {
                apply(query.copy(category = null, categories = categories - name))
            }
            TextButton(onClick = { apply(HistoryQuery(month = query.month, text = query.text)) }) { Text("Reset") }
        }
        if (data != null) {
            Row(Modifier.fillMaxWidth().padding(vertical = 12.dp).height(IntrinsicSize.Min), Arrangement.spacedBy(10.dp)) {
                for (type in listOf(INCOME, EXPENSE)) {
                    val income = type == INCOME
                    val chosen = query.type == type
                    val shape = MaterialTheme.shapes.large
                    val amount = if (income) data.income else data.expense
                    Column(Modifier.weight(1f).fillMaxHeight().clip(shape)
                        .background(if (income) Color(0xFFCCF1DE) else Color(0xFFFFE0CB))
                        .then(if (chosen) Modifier.border(2.dp, Ink, shape) else Modifier)
                        .selectable(chosen) { apply(query.copy(type = if (chosen) null else type)) }
                        .padding(horizontal = 12.dp, vertical = 10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(type.label, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium,
                                color = if (income) Color(0xFF175A49) else Color(0xFF8F3D20))
                            AwanArt(if (income) "flow-in" else "flow-out", Modifier.size(34.dp))
                        }
                        MoneyText(amount, style = if (rupiah(amount).length > 11) MaterialTheme.typography.titleMedium
                            else MaterialTheme.typography.titleLarge, align = TextAlign.Start)
                    }
                }
            }
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("${data.count} transaksi", style = MaterialTheme.typography.titleSmall)
                Text("Bersih ${rupiah(data.net, signed = true)}", style = MaterialTheme.typography.titleMedium)
            }
            if (data.hasTransfers) Text(
                "Hanya biaya transfer yang mengurangi jumlah bersih.",
                Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    if (filtering) HistoryFilter(state, data, onDismiss = { filtering = false }, onApply = ::apply)
}

@Composable
private fun FilterToken(label: String, remove: () -> Unit) {
    InputChip(selected = true, onClick = remove, label = { Text(label) },
        trailingIcon = { Icon(Icons.Outlined.Close, "Hapus filter $label", Modifier.size(16.dp)) })
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DayHeading(line: HistoryLine.Day, today: LocalDate) {
    val day = when (line.date) {
        today -> "Hari ini"
        today.minusDays(1) -> "Kemarin"
        else -> line.date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.forLanguageTag("id-ID"))
    }
    FlowRow(
        Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 4.dp).semantics(mergeDescendants = true) { heading() },
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text("$day · ${dateLabel(line.date)}", Modifier.padding(end = 8.dp), style = MaterialTheme.typography.titleSmall)
        MoneyText(line.net, signed = true, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

internal fun Transaction.accountLabel(names: Map<String, String>): String {
    val source = names.getValue(accountId)
    return toAccountId?.let { "$source ke ${names.getValue(it)}" } ?: source
}

@Composable
internal fun TransactionAmount(row: Transaction, detail: Boolean = false) {
    Column(horizontalAlignment = if (detail) Alignment.Start else Alignment.End) {
        MoneyText(
            if (row.type == EXPENSE) -row.amount else row.amount,
            signed = row.type == INCOME,
            style = if (detail) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleMedium,
            color = if (row.type == INCOME) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface,
            align = if (detail) TextAlign.Start else TextAlign.End,
        )
        if (row.type == TRANSFER && (row.fee > 0 || detail)) {
            Text("Biaya ${rupiah(-row.fee)}", style = MaterialTheme.typography.bodySmall)
        }
    }
}

private val timeFormat = DateTimeFormatter.ofPattern("HH.mm", Locale.forLanguageTag("id-ID"))

@Composable
internal fun SelectedTransaction(state: ScreenState, actions: AppActions, selected: String?, dismiss: () -> Unit) {
    if (selected == null) return
    val row = state.snapshot.transactions.firstOrNull { it.id == selected } ?: return
    val accounts = row.accountLabel(state.snapshot.accounts.associate { it.id to it.name })
    val busy = state.busy
    val date = row.date.atZone(state.zone)
    AureusSheet(
        title = "Detail transaksi",
        onDismiss = dismiss,
        footer = {
            PrimaryButton("Ubah atau hapus", enabled = !busy, onClick = {
                dismiss()
                actions.entry(EntryRequest.Edit(row.id))
            })
        },
    ) {
        ArtBadge(categoryArt(state.snapshot, row.category, row.type), Modifier.size(60.dp))
        Text(if (row.type == TRANSFER) row.type.label else "${row.type.label} · ${row.category}")
        TransactionAmount(row, detail = true)
        Text(row.description, style = MaterialTheme.typography.titleMedium)
        Text("${dateLabel(date.toLocalDate())} · ${date.format(timeFormat)}", style = MaterialTheme.typography.bodyMedium)
        Text(accounts, style = MaterialTheme.typography.bodyMedium)
        HorizontalDivider()
        TextButton(enabled = !busy, onClick = { dismiss(); actions.entry(EntryRequest.Repeat(row.id)) }) {
            Text("Ulangi transaksi")
        }
        TextButton(enabled = !busy, onClick = {
            actions.write("Ditambahkan ke favorit", onCommitted = dismiss) { generation ->
                pinTransaction(row.id, generation)
            }
        }) { Text("Tambahkan ke favorit") }
    }
}
