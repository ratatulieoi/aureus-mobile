package com.aureus.moneytracking.ui.home

import androidx.compose.ui.res.painterResource
import com.aureus.moneytracking.R

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.aureus.moneytracking.contract.LedgerPeriod
import com.aureus.moneytracking.ui.design.AureusSheet
import com.aureus.moneytracking.ui.design.monthLabel
import com.aureus.moneytracking.ui.design.pressMotion
import com.aureus.moneytracking.ui.design.rememberTapSound
import com.aureus.moneytracking.ui.design.MotionChoice
import com.aureus.moneytracking.ui.design.MotionIconButton
import com.aureus.moneytracking.ui.design.MotionTextButton
import com.aureus.moneytracking.ui.design.motionClick
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

internal fun homePeriodLabel(period: LedgerPeriod): String = when (period) {
    LedgerPeriod.AllThroughToday -> "Semua hingga hari ini"
    is LedgerPeriod.Rolling -> if (period.days == 1) "Hari ini" else "${period.days} hari terakhir"
    is LedgerPeriod.Month -> monthLabel(period.value)
}

internal val Indonesian = Locale.forLanguageTag("id-ID")
internal val ShortDate = DateTimeFormatter.ofPattern("d MMM", Indonesian)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HomePeriodControl(
    period: LedgerPeriod, today: LocalDate, hidden: Boolean, onHide: () -> Unit, onPeriod: (LedgerPeriod) -> Unit,
) {
    val tap = rememberTapSound()
    var open by rememberSaveable { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), Arrangement.Center, Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f, fill = false).motionClick(onClickLabel = "Pilih periode ringkasan") { tap(); open = true }
                .heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painterResource(R.drawable.glyph_down), null, Modifier.padding(horizontal = 14.dp).size(16.dp))
            Text(if (period == LedgerPeriod.AllThroughToday) "Total" else homePeriodLabel(period), style = MaterialTheme.typography.labelLarge)
        }
        MotionIconButton(onClick = { tap(); onHide() }, modifier = Modifier.size(44.dp)) {
            Icon(if (hidden) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                if (hidden) "Tampilkan nominal" else "Sembunyikan nominal", Modifier.size(20.dp))
        }
    }
    if (!open) return
    var year by rememberSaveable { mutableIntStateOf((period as? LedgerPeriod.Month)?.value?.year ?: today.year) }
    var years by rememberSaveable { mutableStateOf(false) }
    fun pick(value: LedgerPeriod) {
        open = false
        onPeriod(value)
    }
    AureusSheet(if (years) "Pilih tahun" else "Periode ringkasan", onDismiss = { if (years) years = false else open = false }) {
        if (years) {
            val range = minOf(9999, year + 5) downTo maxOf(1, year - 30)
            ChoiceGrid(range.toList(), { it.toString() }, { it == year }) { year = it; years = false }
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (days in listOf(1, 7, 14, 30, 90, 180, 365, 0)) {
                    val value = if (days == 0) LedgerPeriod.AllThroughToday else LedgerPeriod.Rolling(days)
                    val label = when (days) { 0 -> "Total"; 1 -> "Hari ini"; else -> "$days hari" }
                    MotionChoice(label, period == value) { pick(value) }
                }
            }
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                MotionIconButton(onClick = { tap(); year-- }, enabled = year > 1) { Icon(Icons.Outlined.ChevronLeft, "Tahun sebelumnya") }
                MotionTextButton(onClick = { tap(); years = true }) {
                    Text(year.toString())
                    Icon(painterResource(R.drawable.glyph_down), "Pilih tahun")
                }
                MotionIconButton(onClick = { tap(); year++ }, enabled = year < 9999) { Icon(painterResource(R.drawable.glyph_right), "Tahun berikutnya") }
            }
            val months = (1..12).map { YearMonth.of(year, it) }
            ChoiceGrid(months, { it.month.getDisplayName(java.time.format.TextStyle.SHORT, Indonesian) },
                { period == LedgerPeriod.Month(it) }) { pick(LedgerPeriod.Month(it)) }
            val reset = remember { MutableInteractionSource() }
            OutlinedButton(onClick = {
                val current = LedgerPeriod.Month(YearMonth.from(today))
                if (period != current) tap()
                pick(current)
            }, interactionSource = reset, modifier = Modifier.fillMaxWidth().pressMotion(reset)) {
                Icon(Icons.Outlined.RestartAlt, null, Modifier.size(18.dp))
                Text("Atur ulang ke bulan ini", Modifier.padding(start = 8.dp))
            }
        }
    }
}

@Composable
private fun <T> ChoiceGrid(items: List<T>, label: (T) -> String, active: (T) -> Boolean, choose: (T) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        for (row in items.chunked(3)) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(7.dp)) {
                for (item in row) MotionChoice(label(item), active(item), Modifier.weight(1f)) { choose(item) }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}
