package com.aureus.moneytracking.ui.history

import androidx.compose.ui.res.painterResource
import com.aureus.moneytracking.R

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.aureus.moneytracking.contract.HistoryQuery
import com.aureus.moneytracking.contract.categoryLabel
import com.aureus.moneytracking.contract.Transaction
import com.aureus.moneytracking.contract.TransactionType
import com.aureus.moneytracking.contract.TransactionType.*
import com.aureus.moneytracking.ui.AppActions
import com.aureus.moneytracking.ui.ScreenState
import com.aureus.moneytracking.ui.design.*
import java.time.YearMonth
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

@Composable
internal fun HistoryScreen(
    state: ScreenState, actions: AppActions, bottomPadding: Dp, result: MutableState<Result<HistoryView>?>,
) {
    val query = state.history
    val focus = LocalFocusManager.current
    val tap = rememberTapSound()
    var selected by rememberSaveable(state.ready.generation) { mutableStateOf<String?>(null) }
    // Keep the list position stable while search/filter queries reload the data in place.
    LedgerList(
        state, "history", bottomPadding, background = MaterialTheme.colorScheme.surfaceContainerHigh,
        result = result,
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
                    MotionTextButton(tapSound = true, onClick = { focus.clearFocus(); actions.setHistory(HistoryQuery()) }) {
                        Text("Lihat semua transaksi")
                    }
                }
            }
        }
        itemsIndexed(data.lines, key = { _, line -> line.key }, contentType = { _, line -> line is HistoryLine.Day }) { index, line ->
            when (line) {
                is HistoryLine.Day -> DayHeading(line, state.today)
                is HistoryLine.Entry -> {
                    val row = line.row
                    val accounts = row.accountLabel(data.accounts)
                    val label = row.categoryKey.categoryLabel
                    LedgerEntry(
                        title = row.description.ifBlank { label },
                        subtitle = if (row.type == TRANSFER || row.description == row.category) accounts else "$label · $accounts",
                        first = data.lines.getOrNull(index - 1) is HistoryLine.Day,
                        last = data.lines.getOrNull(index + 1) !is HistoryLine.Entry,
                        art = categoryArt(state.snapshot, row.categoryKey, row.type),
                        onClick = { tap(); focus.clearFocus(); selected = row.id },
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
    val tap = rememberTapSound()
    var filtering by rememberSaveable { mutableStateOf(false) }
    var searchFocused by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val night = isNight
    val categories = query.selectedCategories
    val active = categories.size + listOfNotNull(query.type, query.accountId).size
    fun apply(next: HistoryQuery) {
        focus.clearFocus()
        filtering = false
        actions.setHistory(next)
    }
    Column {
        LedgerHeader("Riwayat", query.month, YearMonth.from(state.today),
            onMonth = { apply(query.copy(month = it)) }, onAll = { apply(query.copy(month = null)) })
        Row(Modifier.fillMaxWidth().padding(bottom = 16.dp),  Arrangement.spacedBy(9.dp), Alignment.CenterVertically) {
            BasicTextField(
                value = query.text,
                onValueChange = { actions.setHistory(query.copy(text = it)) },
                modifier = Modifier.weight(1f).testTag("history.search")
                    .onFocusChanged { searchFocused = it.isFocused }
                    .semantics { contentDescription = "Cari transaksi" },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
                cursorBrush = SolidColor(if (night) colors.primary else Color.Black),
                decorationBox = { input ->
                    Row(Modifier.background(ledgerPanel, RoundedCornerShape(16.dp))
                        .heightIn(min = 46.dp).padding(horizontal = 13.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(painterResource(R.drawable.glyph_search), null, Modifier.size(19.dp), tint = colors.onSurfaceVariant)
                        Box(Modifier.weight(1f)) {
                            if (query.text.isEmpty()) Text("Cari transaksi", style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurfaceVariant)
                            input()
                        }
                        if (query.text.isNotEmpty()) MotionIconButton(tapSound = true, onClick = { actions.setHistory(query.copy(text = "")) }) {
                            Icon(painterResource(R.drawable.glyph_close), "Hapus pencarian", Modifier.size(18.dp))
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
            )
            val source = remember { MutableInteractionSource() }
            val idleFill = if (night) Mist.selection else Color(0xFFCFE7FC)
            val idleText = if (night) colors.onSecondaryContainer else Color(0xFF164D7A)
            val activeFill = if (night) colors.primary else Ink
            val fill by animateColorAsState(if (active == 0) idleFill else activeFill, tween(180), label = "Filter")
            val text by animateColorAsState(if (active == 0) idleText else colors.onPrimary, tween(180), label = "Label")
            val badge = if (night) colors.onPrimary else Color(0xFFE4E997)
            val filterDescription = if (active == 0) "Filter transaksi" else "Filter transaksi, $active aktif"
            Button(
                onClick = { tap(); focus.clearFocus(); filtering = true }, interactionSource = source,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .widthIn(min = 48.dp)
                    .then(if (motionEnabled()) Modifier.animateContentSize(tween(180)) else Modifier)
                    .pressMotion(source)
                    .semantics { contentDescription = filterDescription },
                contentPadding = if (searchFocused) PaddingValues(0.dp) else PaddingValues(horizontal = 12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = fill, contentColor = text),
            ) {
                if (searchFocused) {
                    Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                        Icon(painterResource(R.drawable.glyph_filter), null, Modifier.size(18.dp))
                        if (active > 0) RollingText(
                            active.toString(),
                            Modifier.align(Alignment.TopEnd)
                                .background(badge, RoundedCornerShape(10.dp))
                                .padding(horizontal = 5.dp, vertical = 1.dp),
                            color = activeFill,
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                } else {
                    Icon(painterResource(R.drawable.glyph_filter), null, Modifier.size(18.dp))
                    Text("Filter", Modifier.padding(start = 6.dp))
                    if (active > 0) RollingText(active.toString(), Modifier.padding(start = 5.dp)
                        .background(badge, MaterialTheme.shapes.small).padding(horizontal = 6.dp), color = activeFill)
                }
            }
        }
        if (active > 0) FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            query.type?.let { FilterToken(it.label) { apply(query.copy(type = null)) } }
            query.accountId?.let { id ->
                val name = state.snapshot.accounts.firstOrNull { it.id == id }?.name ?: id
                FilterToken(name) { apply(query.copy(accountId = null)) }
            }
            for (name in categories) FilterToken(name.categoryLabel) {
                apply(query.copy(category = null, categories = categories - name))
            }
            MotionTextButton(tapSound = true, onClick = { apply(HistoryQuery(month = query.month, text = query.text)) }) { Text("Reset") }
        }
        if (data != null) {
            Row(Modifier.fillMaxWidth().padding(bottom = 6.dp).height(IntrinsicSize.Min), Arrangement.spacedBy(10.dp)) {
                for (type in listOf(INCOME, EXPENSE)) {
                    val income = type == INCOME
                    val chosen = query.type == type
                    val shape = MaterialTheme.shapes.large
                    val amount = if (income) data.income else data.expense
                    val source = remember { MutableInteractionSource() }
                    val border = if (night) Mist.selectionBorder else Ink
                    val outline by animateColorAsState(if (chosen) border else border.copy(alpha = 0f), tween(170), label = "Jenis")
                    val tone = flowColors(income)
                    Column(Modifier.weight(1f).fillMaxHeight().pressMotion(source).clip(shape)
                        .background(tone.fill)
                        .border(2.dp, outline, shape)
                        .selectable(chosen, source, LocalIndication.current, role = Role.Button) {
                            tap()
                            apply(query.copy(type = if (chosen) null else type))
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(type.label, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = tone.label)
                            AwanArt(if (income) "flow-in" else "flow-out", Modifier.size(34.dp))
                        }
                        MoneyText(amount, style = if (rupiah(amount).length > 11) MaterialTheme.typography.titleMedium
                            else MaterialTheme.typography.titleLarge, align = TextAlign.Start,
                            color = tone.amount)
                    }
                }
            }
            val detailColor = if (night) colors.onSurfaceVariant else Color(0xFF40596B)
            FlowRow(Modifier.fillMaxWidth().padding(top = 9.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                RollingText("${data.count} transaksi", style = MaterialTheme.typography.bodySmall, color = detailColor)
                Row(Modifier.semantics(mergeDescendants = true) { }, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Selisih", style = MaterialTheme.typography.bodySmall, color = detailColor)
                    MoneyText(data.net, signed = true, style = MaterialTheme.typography.titleLarge.copy(fontSize = 16.05.sp))
                }
            }
            if (data.hasTransfers) Text(
                "Hanya biaya transfer yang mengurangi jumlah bersih.",
                Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
            )
        }
    }
    if (filtering) HistoryFilter(state, data, onDismiss = { filtering = false }, onApply = ::apply)
}

@Composable
private fun FilterToken(label: String, remove: () -> Unit) {
    val tap = rememberTapSound()
    val source = remember { MutableInteractionSource() }
    InputChip(selected = true, onClick = { tap(); remove() }, label = { Text(label) },
        modifier = Modifier.pressMotion(source), interactionSource = source,
        trailingIcon = { Icon(painterResource(R.drawable.glyph_close), "Hapus filter $label", Modifier.size(16.dp)) })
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
        Modifier.fillMaxWidth().padding(top = 22.dp, bottom = 10.dp).semantics(mergeDescendants = true) { heading() },
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(day, style = MaterialTheme.typography.titleLarge.copy(fontSize = 16.05.sp))
            Text(if (line.date.year == today.year) line.date.format(com.aureus.moneytracking.ui.home.ShortDate) else dateLabel(line.date),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        MoneyText(line.net, signed = true, style = MaterialTheme.typography.titleLarge.copy(fontSize = 13.65.sp))
    }
}

internal fun Transaction.accountLabel(names: Map<String, String>): String {
    val source = names.getValue(accountId)
    return toAccountId?.let { "$source → ${names.getValue(it)}" } ?: source
}

@Composable
internal fun TransactionAmount(row: Transaction, detail: Boolean = false) {
    Column(horizontalAlignment = if (detail) Alignment.Start else Alignment.End) {
        MoneyText(
            if (row.type == EXPENSE) -row.amount else row.amount,
            signed = row.type == INCOME,
            style = if (detail) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleLarge.copy(fontSize = 15.sp, lineHeight = 20.sp),
            color = if (row.type == INCOME) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface,
            align = if (detail) TextAlign.Start else TextAlign.End,
        )
        if (row.type == TRANSFER && (row.fee > 0 || detail)) {
            RollingText("Biaya ${rupiah(row.fee)}", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
internal fun SelectedTransaction(state: ScreenState, actions: AppActions, selected: String?, dismiss: () -> Unit) {
    if (selected == null) return
    val row = state.snapshot.transactions.firstOrNull { it.id == selected } ?: return
    com.aureus.moneytracking.ui.home.TransactionDetails(state, actions, row, dismiss = dismiss)
}
