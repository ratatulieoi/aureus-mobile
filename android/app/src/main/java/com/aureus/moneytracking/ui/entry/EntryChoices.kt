package com.aureus.moneytracking.ui.entry

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.aureus.moneytracking.contract.*
import com.aureus.moneytracking.domain.Categories
import com.aureus.moneytracking.domain.LedgerQueries
import com.aureus.moneytracking.ui.Page
import com.aureus.moneytracking.ui.ScreenState
import com.aureus.moneytracking.ui.design.*
import com.aureus.moneytracking.ui.subscriptions.CalendarSheet
import androidx.compose.foundation.horizontalScroll
import com.aureus.moneytracking.ui.AppActions
import com.aureus.moneytracking.ui.accounts.AccountForm
import androidx.compose.foundation.rememberScrollState
import java.time.LocalDate

internal enum class Picker { Category, Source, Destination, Date, Patterns, Discard, Delete }

internal val TransactionType.label: String
    get() = when (this) {
        TransactionType.EXPENSE -> "Pengeluaran"
        TransactionType.INCOME -> "Pemasukan"
        TransactionType.TRANSFER -> TRANSFER_CATEGORY
    }

@Composable
internal fun TypeSelector(selected: TransactionType, enabled: Boolean, onSelect: (TransactionType) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val stack = LocalDensity.current.fontScale > 1.25f
    val types = listOf(TransactionType.EXPENSE, TransactionType.INCOME, TransactionType.TRANSFER)
    val container = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(colors.surfaceContainer).selectableGroup()
    val option: @Composable (TransactionType, Modifier) -> Unit = { type, modifier ->
            val active = type == selected
            Box(
                modifier
                    .clip(MaterialTheme.shapes.medium)
                    .background(if (active) colors.inverseSurface else colors.surfaceContainer)
                    .selectable(active, enabled = enabled, role = Role.RadioButton, onClick = { onSelect(type) })
                    .heightIn(min = 48.dp).padding(vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(type.label, textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium,
                    color = if (active) colors.inverseOnSurface else colors.onSurfaceVariant)
            }
    }
    if (stack) Column(container) { types.forEach { option(it, Modifier.fillMaxWidth()) } }
    else Row(container) {
        types.forEach { option(it, Modifier.weight(if (it == TransactionType.TRANSFER) 0.86f else 1.1f)) }
    }
}

@Composable
internal fun EntryDetails(
    state: ScreenState,
    form: EntryForm,
    original: Transaction?,
    onCategory: (String) -> Unit,
    onSwap: () -> Unit,
    onPick: (Picker) -> Unit,
) {
    val accounts = state.snapshot.accounts
    val source = accounts.find { it.id == form.accountId }
    val destination = accounts.find { it.id == form.toAccountId }
    val categories = Categories.list(state.snapshot.categories, form.type)
    val available = form.category in categories
    val retained = original?.type == form.type && original.category == form.category
    if (!form.transfer) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                (listOfNotNull(form.category.takeIf { retained && !available }) + categories).forEach { name ->
                    val active = name == form.category
                    Column(Modifier.width(82.dp).clip(MaterialTheme.shapes.medium)
                        .background(if (active) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface)
                        .selectable(active, enabled = !state.busy, role = Role.RadioButton, onClick = { onCategory(name) })
                        .padding(vertical = 5.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        ArtBadge(categoryArt(state.snapshot, name, form.type), Modifier.size(38.dp))
                        Text(name, textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall, maxLines = 2,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    }
                }
            }
            TextButton(onClick = { onPick(Picker.Category) }, enabled = !state.busy, contentPadding = PaddingValues(6.dp)) {
                Text(if (form.category.isEmpty()) "Pilih kategori" else "Semua")
            }
        }
        if (!available && !retained && form.category.isNotBlank()) InlineError("Pilih kategori yang masih tersedia.")
    }
    val date = when (form.date) {
        state.today -> "Hari ini"
        state.today.minusDays(1) -> "Kemarin"
        else -> dateLabel(form.date)
    }
    if (form.transfer) {
        LedgerRow(source?.name ?: "Pilih akun asal", subtitle = "Dari", art = "account-wallet",
            onClick = if (state.busy) null else ({ onPick(Picker.Source) })) {
            Icon(Icons.Outlined.ExpandMore, "Akun asal")
        }
        if (destination != null) TextButton(onClick = onSwap, enabled = !state.busy) {
            AwanArt("transfer", Modifier.size(22.dp))
            Text("Tukar akun", Modifier.padding(start = 6.dp))
        }
        val needsAccount = accounts.size < 2
        LedgerRow(
            title = destination?.name ?: if (needsAccount) "Tambah akun tujuan" else "Pilih akun tujuan",
            subtitle = "Ke", art = "account-wallet",
            onClick = if (state.busy) null else ({ onPick(Picker.Destination) }),
        ) { Icon(Icons.Outlined.ExpandMore, "Akun tujuan") }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (!form.transfer) {
            TextButton(
                onClick = { onPick(Picker.Source) }, modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                enabled = !state.busy, contentPadding = PaddingValues(4.dp),
            ) {
                AwanArt("account-wallet", Modifier.size(22.dp))
                Spacer(Modifier.width(6.dp))
                Text(source?.name ?: "Pilih akun")
            }
            VerticalDivider(Modifier.height(20.dp))
        }
        TextButton(
            onClick = { onPick(Picker.Date) }, modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            enabled = !state.busy, contentPadding = PaddingValues(4.dp),
        ) {
            Icon(Icons.Outlined.DateRange, "Tanggal transaksi", Modifier.size(20.dp))
            Spacer(Modifier.width(6.dp))
            Text(date)
        }
    }
    if (form.date > state.today) {
        Text(
            if (original?.date?.atZone(state.zone)?.toLocalDate() == form.date) "Tanggal asli dari impor."
            else "Pilih hari ini atau tanggal sebelumnya.", style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
internal fun ChoiceSheet(
    picker: Picker,
    state: ScreenState,
    actions: AppActions,
    form: EntryForm,
    original: Transaction?,
    onChange: (EntryForm) -> Unit,
    onManage: (Page) -> Unit,
    dismiss: () -> Unit,
) {
    val category = picker == Picker.Category
    val destination = picker == Picker.Destination
    var creating by rememberSaveable { mutableStateOf(destination && state.snapshot.accounts.size == 1) }
    fun applyAccount(id: String) {
        onChange(if (destination) form.copy(toAccountId = id)
        else form.copy(accountId = id, toAccountId = form.toAccountId?.takeUnless { it == id }))
    }
    if (creating) {
        AccountForm(state, actions, null, dismiss, ::applyAccount)
        return
    }
    val title = when {
        category -> "Pilih kategori"
        destination -> "Akun tujuan"
        form.transfer -> "Akun asal"
        else -> "Pilih akun"
    }
    AureusSheet(
        title, onDismiss = dismiss,
        footer = {
            TextButton(onClick = { onManage(if (category) Page.CATEGORIES else Page.ACCOUNTS) }) {
                Text(if (category) "Kelola kategori" else "Kelola akun")
            }
        },
    ) {
        if (category) {
            val names = Categories.list(state.snapshot.categories, form.type)
            val legacy = original?.takeIf { it.type == form.type && it.category !in names }?.category
            CategoryGrid(state.snapshot, form.type, listOfNotNull(legacy) + names, form.category) { name ->
                onChange(form.copy(category = name))
            }
        } else {
            TextButton(onClick = { creating = true }) { Text("Tambah akun") }
            state.snapshot.accounts.filterNot { destination && it.id == form.accountId }.forEach { account ->
                LedgerRow(account.name, art = "account-wallet", onClick = { applyAccount(account.id) }) {
                    if (account.id == (if (destination) form.toAccountId else form.accountId)) Icon(Icons.Outlined.Check, "Dipilih")
                }
            }
        }
    }
}

@Composable
internal fun DateSheet(form: EntryForm, today: LocalDate, onPick: (LocalDate) -> Unit, dismiss: () -> Unit) {
    CalendarSheet("Tanggal transaksi", minOf(form.date, today), today, false, onPick, dismiss)
}

@Composable
internal fun PatternsSheet(
    state: ScreenState,
    form: EntryForm,
    onChange: (EntryForm) -> Unit,
    dismiss: () -> Unit,
) {
    val data = state.snapshot
    val recent = remember(data, form.type, form.category) { LedgerQueries.recent(data, form.type, form.category) }
    val pins = data.templates
    AureusSheet("Gunakan lagi", onDismiss = dismiss) {
        if (pins.isNotEmpty()) {
            SectionLabel("Favorit")
            pins.forEach { item ->
                LedgerRow(item.description, subtitle = "${item.type.label} · ${item.category}", art = categoryArt(data, item.category, item.type),
                    onClick = { onChange(item.form(form.date)) }) { MoneyText(item.amount) }
            }
        }
        SectionLabel("Gunakan transaksi sebelumnya")
        if (form.category.isEmpty()) Text("Pilih kategori untuk melihat transaksi sebelumnya.")
        else if (recent.isEmpty()) Text("Belum ada transaksi sebelumnya")
        recent.forEach { item ->
            LedgerRow(item.description, subtitle = dateLabel(item.date.atZone(state.zone).toLocalDate()),
                onClick = { onChange(form.copy(amount = item.amount.toString(), description = item.description)) }) {
                MoneyText(item.amount)
            }
        }
    }
}
