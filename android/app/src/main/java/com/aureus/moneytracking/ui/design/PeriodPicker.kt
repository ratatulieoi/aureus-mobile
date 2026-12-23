package com.aureus.moneytracking.ui.design

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.aureus.moneytracking.R
import com.aureus.moneytracking.domain.INDONESIAN
import java.time.YearMonth
import java.time.format.TextStyle

private val CellGap = 8.dp
private val PickerCell = Modifier.heightIn(min = 48.dp)

@Composable
internal fun PeriodPicker(
    title: String,
    selected: YearMonth?,
    initialYear: Int,
    onMonth: (YearMonth) -> Unit,
    onDismiss: () -> Unit,
    latest: YearMonth = YearMonth.of(9999, 12),
    yearRange: (Int) -> IntRange = { 1..latest.year },
    presets: @Composable () -> Unit = {},
    afterMonths: @Composable () -> Unit = {},
    footer: @Composable (showingYears: Boolean) -> Unit,
) {
    var requestedYear by rememberSaveable { mutableIntStateOf(initialYear) }
    val year = requestedYear.coerceIn(1, latest.year)
    var showingYears by rememberSaveable { mutableStateOf(false) }
    // Back from the year grid returns to the month choices without hiding the sheet.
    val back: () -> Unit = if (showingYears) ({ showingYears = false }) else onDismiss
    AureusSheet(
        title = if (showingYears) "Pilih tahun" else title,
        onDismiss = back,
        guardDismissal = showingYears,
        footer = { footer(showingYears) },
    ) {
        Crossfade(showingYears, animationSpec = tween(if (motionEnabled()) 180 else 0), label = "Periode") { years ->
            if (years) {
                YearGrid(yearRange(year), year) { requestedYear = it; showingYears = false }
            } else Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                presets()
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    MotionIconButton(tapSound = true, onClick = { requestedYear = year - 1 }, enabled = year > 1) {
                        Icon(Icons.Outlined.ChevronLeft, "Tahun sebelumnya")
                    }
                    MotionTextButton(tapSound = true, onClick = { showingYears = true }, modifier = Modifier.weight(1f)) {
                        RollingText(year.toString(), style = MaterialTheme.typography.titleMedium)
                        Icon(painterResource(R.drawable.glyph_down), "Pilih tahun")
                    }
                    MotionIconButton(tapSound = true, onClick = { requestedYear = year + 1 }, enabled = year < latest.year) {
                        Icon(Icons.Outlined.ChevronRight, "Tahun berikutnya")
                    }
                }
                val lastMonth = if (year == latest.year) latest.monthValue else 12
                val months = (1..lastMonth).map { YearMonth.of(year, it) }
                PeriodGrid(months, selected, { it.month.getDisplayName(TextStyle.SHORT, INDONESIAN) }, onPick = onMonth)
                afterMonths()
            }
        }
    }
}

@Composable
internal fun <T> PeriodGrid(
    items: List<T>, selected: T?, label: (T) -> String, preferredColumns: Int = 3, onPick: (T) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val labels = items.map(label)
        val columns = choiceColumns(maxWidth, labels, preferredColumns)
        Column(verticalArrangement = Arrangement.spacedBy(CellGap)) {
            for (row in items.indices.chunked(columns)) {
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(CellGap)) {
                    for (index in row) {
                        val item = items[index]
                        MotionChoice(labels[index], item == selected, PickerCell.weight(1f)) { onPick(item) }
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun YearGrid(range: IntRange, year: Int, onPick: (Int) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = choiceColumns(maxWidth, listOf("9999"), 3)
        val selectedRow = (range.last - year) / columns
        val height = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
        // The sheet itself scrolls. Give the lazy year list a bounded viewport within it.
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            modifier = Modifier.heightIn(max = (height * .5f).coerceIn(48.dp, 360.dp)),
            state = rememberLazyGridState((selectedRow - 1).coerceAtLeast(0) * columns),
            horizontalArrangement = Arrangement.spacedBy(CellGap),
            verticalArrangement = Arrangement.spacedBy(CellGap),
        ) {
            items(range.last - range.first + 1) { index ->
                val value = range.last - index
                MotionChoice(value.toString(), value == year, PickerCell) { onPick(value) }
            }
        }
    }
}

@Composable
private fun choiceColumns(maxWidth: Dp, labels: List<String>, preferred: Int): Int {
    val measurer = rememberTextMeasurer(cacheSize = 12)
    val style = MaterialTheme.typography.labelMedium
    val width = remember(labels, style, measurer) {
        labels.maxOf { measurer.measure(it, style, maxLines = 1).size.width }
    }
    // Allow for the choice's horizontal padding and pixel rounding. Keep eight presets in even rows.
    val cell = with(LocalDensity.current) { width.toDp() } + 20.dp
    return when {
        maxWidth >= cell * preferred + CellGap * (preferred - 1) -> preferred
        maxWidth >= cell * 2 + CellGap -> 2
        else -> 1
    }
}
