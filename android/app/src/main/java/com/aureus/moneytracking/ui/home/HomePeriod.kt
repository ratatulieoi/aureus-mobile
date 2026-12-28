package com.aureus.moneytracking.ui.home

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.aureus.moneytracking.R
import com.aureus.moneytracking.contract.LedgerPeriod
import com.aureus.moneytracking.domain.INDONESIAN
import com.aureus.moneytracking.ui.design.*
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

internal fun homePeriodLabel(period: LedgerPeriod): String = when (period) {
    LedgerPeriod.AllThroughToday -> "Semua hingga hari ini"
    is LedgerPeriod.Rolling -> if (period.days == 1) "Hari ini" else "${period.days} hari terakhir"
    is LedgerPeriod.Month -> monthLabel(period.value)
}

internal val ShortDate = DateTimeFormatter.ofPattern("d MMM", INDONESIAN)
private val periodPresets = listOf(1, 7, 14, 30, 90, 180, 365).map { LedgerPeriod.Rolling(it) } + LedgerPeriod.AllThroughToday

@Composable
internal fun HomePeriodControl(
    period: LedgerPeriod, today: LocalDate, hidden: Boolean, onHide: () -> Unit, onPeriod: (LedgerPeriod) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tap = rememberTapSound()
    var open by rememberSaveable { mutableStateOf(false) }
    Row(modifier.fillMaxWidth(), Arrangement.Center, Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f, fill = false).motionClick(onClickLabel = "Pilih periode ringkasan") { tap(); open = true }
                .heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painterResource(R.drawable.glyph_down), null, Modifier.padding(horizontal = 14.dp).size(16.dp))
            RollingText(if (period == LedgerPeriod.AllThroughToday) "Total" else homePeriodLabel(period), style = MaterialTheme.typography.labelLarge)
        }
        MotionIconButton(onClick = { tap(); onHide() }, modifier = Modifier.size(44.dp)) {
            Icon(if (hidden) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                if (hidden) "Tampilkan nominal" else "Sembunyikan nominal", Modifier.size(20.dp))
        }
    }
    if (!open) return
    val selected = (period as? LedgerPeriod.Month)?.value
    fun pick(value: LedgerPeriod) {
        open = false
        onPeriod(value)
    }
    PeriodPicker(
        title = "Periode ringkasan",
        selected = selected,
        initialYear = selected?.year ?: today.year,
        onMonth = { pick(LedgerPeriod.Month(it)) },
        onDismiss = { open = false },
        yearRange = { maxOf(1, it - 30)..minOf(9999, it + 5) },
        presets = {
            PeriodGrid(periodPresets, period, label = {
                when {
                    it !is LedgerPeriod.Rolling -> "Total"
                    it.days == 1 -> "Hari ini"
                    else -> "${it.days} hari"
                }
            }, preferredColumns = 4, onPick = ::pick)
        },
    ) { showingYears ->
        if (!showingYears) {
            val reset = remember { MutableInteractionSource() }
            OutlinedButton(onClick = {
                val current = LedgerPeriod.Month(YearMonth.from(today))
                if (period != current) tap()
                pick(current)
            }, interactionSource = reset, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).pressMotion(reset)) {
                Icon(Icons.Outlined.RestartAlt, null, Modifier.size(18.dp))
                Text("Atur ulang ke bulan ini", Modifier.padding(start = 8.dp), textAlign = TextAlign.Center)
            }
        }
    }
}
