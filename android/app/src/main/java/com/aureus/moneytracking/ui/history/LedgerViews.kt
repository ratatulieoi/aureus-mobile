package com.aureus.moneytracking.ui.history

import androidx.compose.ui.res.painterResource
import com.aureus.moneytracking.R

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import com.aureus.moneytracking.ui.design.Ink
import androidx.compose.material3.ButtonDefaults
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.aureus.moneytracking.ui.ScreenState
import com.aureus.moneytracking.ui.design.InlineError
import com.aureus.moneytracking.ui.design.PageGutter
import com.aureus.moneytracking.ui.design.monthLabel
import com.aureus.moneytracking.ui.design.MotionChoice
import com.aureus.moneytracking.ui.design.MotionIconButton
import com.aureus.moneytracking.ui.design.MotionTextButton
import com.aureus.moneytracking.ui.home.Indonesian
import java.time.YearMonth
import java.time.format.TextStyle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun <T : Any> LedgerList(
    state: ScreenState,
    selection: Any,
    bottomPadding: Dp,
    background: Color,
    load: () -> T,
    result: MutableState<Result<T>?> = remember(state.snapshot, state.zone, state.today, selection) { mutableStateOf<Result<T>?>(null) },
    header: @Composable (T?) -> Unit,
    content: LazyListScope.(T) -> Unit,
) {
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(result, attempt) {
        if (result.value?.isSuccess == true) return@LaunchedEffect
        result.value = try {
            Result.success(withContext(Dispatchers.Default) { load() })
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            Result.failure(IllegalStateException())
        }
    }
    val loaded = result.value
    val data = loaded?.getOrNull()
    val position = rememberSaveable(selection, saver = LazyListState.Saver) { LazyListState() }
    // A temporary one-row list must not clamp the saved position while a tab reloads.
    val pendingPosition = rememberLazyListState()
    LazyColumn(
        state = if (data == null) pendingPosition else position,
        modifier = Modifier.fillMaxSize().background(background).windowInsetsPadding(
            WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
        ).imePadding(),
        contentPadding = PaddingValues(start = PageGutter, end = PageGutter, bottom = bottomPadding + 16.dp),
    ) {
        item(key = "header:controls") { header(data) }
        when {
            data != null -> content(data)
            loaded == null -> item(key = "header:loading") { LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 20.dp)) }
            else -> item(key = "header:error") {
                InlineError("Data transaksi tidak dapat ditampilkan.", Modifier.padding(top = 20.dp)) { attempt++ }
            }
        }
    }
}

@Composable
internal fun MonthControl(
    month: YearMonth?,
    current: YearMonth,
    onMonth: (YearMonth) -> Unit,
    onAll: (() -> Unit)? = null,
    latest: YearMonth = YearMonth.of(9999, 12),
    compact: Boolean = false,
) {
    var picking by rememberSaveable { mutableStateOf(false) }
    val base = (month ?: current).coerceAtMost(latest)
    Row(if (compact) Modifier else Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (!compact) MotionIconButton(tapSound = true, onClick = { onMonth(base.minusMonths(1)) }, enabled = base > YearMonth.of(1, 1)) {
            Icon(Icons.Outlined.ChevronLeft, "Bulan sebelumnya")
        }
        MotionTextButton(tapSound = true, onClick = { picking = true },
            modifier = if (compact) Modifier.heightIn(min = 44.dp) else Modifier.weight(1f).heightIn(min = 48.dp),
            contentPadding = PaddingValues(horizontal = if (compact) 4.dp else 12.dp),
            colors = ButtonDefaults.textButtonColors(contentColor = Ink)) {
            Icon(painterResource(R.drawable.glyph_calendar), null, Modifier.size(if (compact) 16.dp else 24.dp))
            Text(month?.let(::monthLabel) ?: "Semua bulan",
                Modifier.then(if (compact) Modifier else Modifier.weight(1f, fill = false)).padding(horizontal = 3.dp),
                style = if (compact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.titleMedium)
            Icon(painterResource(R.drawable.glyph_down), null, Modifier.size(if (compact) 14.dp else 24.dp).flipWhen(picking))
        }
        if (!compact) MotionIconButton(tapSound = true, onClick = { onMonth(base.plusMonths(1)) }, enabled = base < latest) {
            Icon(Icons.Outlined.ChevronRight, "Bulan berikutnya")
        }
    }
    if (!picking) return
    var year by rememberSaveable { mutableIntStateOf(base.year) }
    var years by rememberSaveable { mutableStateOf(false) }
    fun pick(value: YearMonth) {
        picking = false
        onMonth(value)
    }
    AlertDialog(
        onDismissRequest = { if (years) years = false else picking = false },
        title = { Text(if (years) "Pilih tahun" else "Pilih bulan") },
        text = {
            val panel = Modifier.revealPanel(years)
            if (years) {
                LazyVerticalGrid(
                    modifier = panel,
                    columns = GridCells.Fixed(3),
                    state = rememberLazyGridState((latest.year - year - 3).coerceAtLeast(0)),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    items(latest.year) { index ->
                        val value = latest.year - index
                        MotionChoice(value.toString(), value == year) {
                            year = value
                            years = false
                        }
                    }
                }
            } else {
                LazyColumn(panel, verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    item {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            MotionIconButton(tapSound = true, onClick = { year-- }, enabled = year > 1) {
                                Icon(Icons.Outlined.ChevronLeft, "Tahun sebelumnya")
                            }
                            MotionTextButton(tapSound = true, onClick = { years = true }, modifier = Modifier.weight(1f)) {
                                Text(year.toString(), style = MaterialTheme.typography.titleMedium)
                                Icon(painterResource(R.drawable.glyph_down), "Pilih tahun")
                            }
                            MotionIconButton(tapSound = true, onClick = { year++ }, enabled = year < latest.year) {
                                Icon(painterResource(R.drawable.glyph_right), "Tahun berikutnya")
                            }
                        }
                    }
                    if (onAll != null) item {
                        MotionChoice("Semua bulan", month == null, Modifier.fillMaxWidth()) {
                            picking = false
                            onAll()
                        }
                    }
                    items(4) { row ->
                        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(7.dp)) {
                            repeat(3) { column ->
                                val value = YearMonth.of(year, row * 3 + column + 1)
                                if (value <= latest) MotionChoice(
                                    value.month.getDisplayName(TextStyle.SHORT, Indonesian), month == value, Modifier.weight(1f),
                                ) { pick(value) }
                                else Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                    if (compact) item {
                        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(7.dp)) {
                            MotionTextButton(tapSound = true, onClick = { pick(base.minusMonths(1)) },
                                enabled = base > YearMonth.of(1, 1), modifier = Modifier.weight(1f)) {
                                Text("Bulan sebelumnya")
                            }
                            MotionTextButton(tapSound = true, onClick = { pick(base.plusMonths(1)) },
                                enabled = base < latest, modifier = Modifier.weight(1f)) {
                                Text("Bulan berikutnya")
                            }
                        }
                    }
                }
            }
        },
        dismissButton = { MotionTextButton(tapSound = true, onClick = { pick(current) }, enabled = current <= latest) { Text("Bulan ini") } },
        confirmButton = { MotionTextButton(tapSound = true, onClick = { picking = false }) { Text("Batal") } },
    )
}
