package com.aureus.moneytracking.ui.history

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun HistoryScreen(state: ScreenState, actions: AppActions, bottomPadding: Dp) {
    val query = state.history
    val focus = LocalFocusManager.current
    var selected by rememberSaveable(state.ready.generation) { mutableStateOf<String?>(null) }
    LedgerList(
        state, query, bottomPadding,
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
                is HistoryLine.Day -> DayHeading(line)
                is HistoryLine.Entry -> {
                    val row = line.row
                    val accounts = row.accountLabel(data.accounts)
                    LedgerRow(
                        title = row.description,
                        subtitle = "${row.type.label} · ${row.category} · ${row.date.atZone(state.zone).format(timeFormat)} · $accounts",
                        icon = categoryIcon(row.category),
                        onClick = { focus.clearFocus(); selected = row.id },
                    ) { TransactionAmount(row) }
                }
            }
        }
    }
    state.snapshot.transactions.firstOrNull { it.id == selected }?.let { row ->
        TransactionDetails(
            row, row.accountLabel(state.snapshot.accounts.associate { it.id to it.name }),
            state.zone, actions, state.busy,
        ) { selected = null }
    }
}

private enum class Filter(val title: String) { CATEGORY("Kategori"), ACCOUNT("Akun") }

private val TransactionType.label: String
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
    var filter by rememberSaveable { mutableStateOf<Filter?>(null) }
    fun apply(next: HistoryQuery) {
        focus.clearFocus()
        filter = null
        actions.setHistory(next)
    }
    Column {
        ScreenHeader("Riwayat") {
            if (query != HistoryQuery()) {
                TextButton(onClick = { apply(HistoryQuery()) }) { Text("Atur ulang") }
            }
        }
        MonthControl(query.month, YearMonth.from(state.today),
            onMonth = { apply(query.copy(month = it)) }, onAll = { apply(query.copy(month = null)) })
        OutlinedTextField(
            value = query.text,
            onValueChange = { actions.setHistory(query.copy(text = it)) },
            modifier = Modifier.fillMaxWidth().testTag("history.search"),
            singleLine = true,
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
        FlowRow(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (option in Filter.entries) {
                val value = when (option) {
                    Filter.CATEGORY -> query.category
                    Filter.ACCOUNT -> query.accountId?.let { id -> state.snapshot.accounts.firstOrNull { it.id == id }?.name }
                }
                FilterChip(
                    selected = value != null,
                    onClick = { focus.clearFocus(); filter = option },
                    modifier = Modifier.heightIn(min = 48.dp),
                    label = { Text(if (value == null) option.title else "${option.title} · $value") },
                    trailingIcon = { Icon(Icons.Outlined.ExpandMore, null, Modifier.size(18.dp)) },
                )
            }
        }
        if (data != null) {
            FlowRow(
                Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (type in TransactionType.entries) {
                    FilterChip(
                        selected = query.type == type,
                        onClick = { apply(query.copy(type = if (query.type == type) null else type)) },
                        modifier = Modifier.heightIn(min = 48.dp),
                        label = {
                            Column {
                                Text(type.label)
                                when (type) {
                                    INCOME -> MoneyText(data.income, signed = true, color = MaterialTheme.colorScheme.tertiary)
                                    EXPENSE -> MoneyText(-data.expense)
                                    TRANSFER -> Unit
                                }
                            }
                        },
                    )
                }
            }
            FlowRow(
                Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text("${data.count} transaksi", style = MaterialTheme.typography.titleSmall)
                Text("Bersih ${rupiah(data.net, signed = true)}", style = MaterialTheme.typography.titleSmall)
            }
            if (data.hasTransfers) Text(
                "Hanya biaya transfer yang mengurangi jumlah bersih.",
                Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    val option = filter ?: return
    if (data != null) AlertDialog(
        onDismissRequest = { filter = null },
        title = { Text(option.title) },
        text = {
            LazyColumn {
                when (option) {
                    Filter.CATEGORY -> {
                        item { Choice("Semua kategori", query.category == null) { apply(query.copy(category = null)) } }
                        items(data.categories) { name ->
                            Choice(name, name == query.category) { apply(query.copy(category = name)) }
                        }
                    }
                    Filter.ACCOUNT -> {
                        item { Choice("Semua akun", query.accountId == null) { apply(query.copy(accountId = null)) } }
                        items(state.snapshot.accounts) { account ->
                            Choice(account.name, account.id == query.accountId) { apply(query.copy(accountId = account.id)) }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { filter = null }) { Text("Batal") } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DayHeading(line: HistoryLine.Day) {
    FlowRow(
        Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 4.dp).semantics(mergeDescendants = true) { heading() },
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(dateLabel(line.date), Modifier.padding(end = 8.dp), style = MaterialTheme.typography.titleSmall)
        MoneyText(line.net, signed = true, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun Transaction.accountLabel(names: Map<String, String>): String {
    val source = names.getValue(accountId)
    return toAccountId?.let { "$source ke ${names.getValue(it)}" } ?: source
}

@Composable
private fun TransactionAmount(row: Transaction, detail: Boolean = false) {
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
private fun TransactionDetails(
    row: Transaction,
    accounts: String,
    zone: ZoneId,
    actions: AppActions,
    busy: Boolean,
    dismiss: () -> Unit,
) {
    val date = row.date.atZone(zone)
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
