package com.aureus.moneytracking.ui.home

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.aureus.moneytracking.contract.LedgerPeriod
import com.aureus.moneytracking.ui.design.LedgerRow
import com.aureus.moneytracking.ui.design.monthLabel
import java.time.LocalDate
import java.time.YearMonth

internal fun homePeriodLabel(period: LedgerPeriod): String = when (period) {
    LedgerPeriod.AllThroughToday -> "Semua hingga hari ini"
    is LedgerPeriod.Rolling -> if (period.days == 1) "Hari ini" else "${period.days} hari terakhir"
    is LedgerPeriod.Month -> monthLabel(period.value)
}

@Composable
internal fun HomePeriodControl(period: LedgerPeriod, today: LocalDate, onPeriod: (LedgerPeriod) -> Unit) {
    var picker by rememberSaveable { mutableStateOf<String?>(null) }
    Row(
        Modifier.fillMaxWidth().padding(bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            Modifier.weight(1f, fill = false)
                .combinedClickable(
                    role = Role.Button,
                    onClickLabel = "Pilih bulan",
                    onLongClickLabel = "Pilih rentang hari",
                    onClick = { picker = "month" },
                    onLongClick = { picker = "range" },
                )
                .heightIn(min = 48.dp).padding(horizontal = 4.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Icons.Outlined.CalendarMonth, null, Modifier.size(20.dp))
            Text(homePeriodLabel(period), Modifier.weight(1f, fill = false), style = MaterialTheme.typography.bodyMedium)
            Icon(Icons.Outlined.ExpandMore, null, Modifier.size(20.dp))
        }
        IconButton(onClick = { picker = "range" }) {
            Icon(Icons.Outlined.Timer, "Pilih rentang hari")
        }
    }
    when (picker) {
        "range" -> AlertDialog(
            onDismissRequest = { picker = null },
            title = { Text("Pilih rentang hari") },
            text = {
                LazyColumn {
                    items(listOf(1, 7, 14, 30, 90, 180, 365)) { days ->
                        val value = LedgerPeriod.Rolling(days)
                        PeriodChoice(homePeriodLabel(value), period == value) {
                            picker = null
                            onPeriod(value)
                        }
                    }
                    item {
                        PeriodChoice(homePeriodLabel(LedgerPeriod.AllThroughToday), period == LedgerPeriod.AllThroughToday) {
                            picker = null
                            onPeriod(LedgerPeriod.AllThroughToday)
                        }
                    }
                }
            },
            dismissButton = { TextButton(onClick = { picker = "month" }) { Text("Pilih bulan") } },
            confirmButton = { TextButton(onClick = { picker = null }) { Text("Batal") } },
        )
        "month" -> HomeMonthPicker(
            (period as? LedgerPeriod.Month)?.value ?: YearMonth.from(today),
            YearMonth.from(today),
            onDismiss = { picker = null },
            onRange = { picker = "range" },
            onMonth = {
                picker = null
                onPeriod(LedgerPeriod.Month(it))
            },
        )
    }
}

@Composable
private fun HomeMonthPicker(
    initial: YearMonth,
    current: YearMonth,
    onDismiss: () -> Unit,
    onRange: () -> Unit,
    onMonth: (YearMonth) -> Unit,
) {
    var year by rememberSaveable { mutableIntStateOf(initial.year.coerceAtMost(current.year)) }
    var years by rememberSaveable { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { if (years) years = false else onDismiss() },
        title = { Text(if (years) "Pilih tahun" else "Pilih bulan") },
        text = {
            if (years) {
                LazyColumn(state = rememberLazyListState((current.year - year - 2).coerceAtLeast(0))) {
                    items(current.year) { index ->
                        val value = current.year - index
                        PeriodChoice(value.toString(), year == value) {
                            year = value
                            years = false
                        }
                    }
                }
            } else {
                LazyColumn {
                    item {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { year-- }, enabled = year > 1) {
                                Icon(Icons.Outlined.ChevronLeft, "Tahun sebelumnya")
                            }
                            TextButton(onClick = { years = true }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                                Text(year.toString())
                                Icon(Icons.Outlined.ExpandMore, "Pilih tahun")
                            }
                            IconButton(onClick = { year++ }, enabled = year < current.year) {
                                Icon(Icons.Outlined.ChevronRight, "Tahun berikutnya")
                            }
                        }
                    }
                    items(if (year == current.year) current.monthValue else 12) { index ->
                        val month = YearMonth.of(year, index + 1)
                        PeriodChoice(monthLabel(month), month == initial) { onMonth(month) }
                    }
                }
            }
        },
        dismissButton = { TextButton(onClick = onRange) { Text("Rentang hari") } },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Batal") } },
    )
}

@Composable
private fun PeriodChoice(label: String, active: Boolean, onClick: () -> Unit) {
    LedgerRow(label, modifier = Modifier.semantics { selected = active }, onClick = onClick) {
        if (active) Icon(Icons.Outlined.Check, null, tint = MaterialTheme.colorScheme.primary)
    }
}
