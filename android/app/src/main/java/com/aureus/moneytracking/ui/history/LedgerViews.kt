package com.aureus.moneytracking.ui.history

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.aureus.moneytracking.R
import com.aureus.moneytracking.ui.ScreenState
import com.aureus.moneytracking.ui.design.*
import java.time.YearMonth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal val ledgerPanel: Color
    @Composable get() = if (isNight) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.surface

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
    // Leave room for the ledger title and export action at larger font sizes.
    val windowWidth = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
    val width = if (compact) Modifier.widthIn(max = windowWidth * .46f) else Modifier.fillMaxWidth()
    Row(width, verticalAlignment = Alignment.CenterVertically) {
        if (!compact) MotionIconButton(tapSound = true, onClick = { onMonth(base.minusMonths(1)) }, enabled = base > YearMonth.of(1, 1)) {
            Icon(Icons.Outlined.ChevronLeft, "Bulan sebelumnya")
        }
        MotionTextButton(tapSound = true, onClick = { picking = true },
            modifier = if (compact) Modifier.heightIn(min = 44.dp) else Modifier.weight(1f).heightIn(min = 48.dp),
            contentPadding = PaddingValues(horizontal = if (compact) 4.dp else 12.dp),
            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface)) {
            Icon(painterResource(R.drawable.glyph_calendar), null, Modifier.size(if (compact) 16.dp else 24.dp))
            RollingText(month?.let(::monthLabel) ?: "Semua bulan",
                Modifier.weight(1f, fill = false).padding(horizontal = 3.dp), textAlign = TextAlign.Center,
                style = if (compact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.titleMedium)
            Icon(painterResource(R.drawable.glyph_down), null, Modifier.size(if (compact) 14.dp else 24.dp).flipWhen(picking))
        }
        if (!compact) MotionIconButton(tapSound = true, onClick = { onMonth(base.plusMonths(1)) }, enabled = base < latest) {
            Icon(Icons.Outlined.ChevronRight, "Bulan berikutnya")
        }
    }
    if (!picking) return
    fun pick(value: YearMonth) {
        picking = false
        onMonth(value)
    }
    PeriodPicker(
        title = "Pilih bulan",
        selected = month,
        initialYear = base.year,
        onMonth = ::pick,
        onDismiss = { picking = false },
        latest = latest,
        presets = {
            if (onAll != null) {
                MotionChoice("Semua bulan", month == null, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    picking = false
                    onAll()
                }
            }
        },
        afterMonths = {
            if (compact) {
                Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer, MaterialTheme.shapes.medium),
                    verticalAlignment = Alignment.CenterVertically) {
                    MotionIconButton(tapSound = true, onClick = { pick(base.minusMonths(1)) }, enabled = base > YearMonth.of(1, 1)) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Bulan sebelumnya")
                    }
                    RollingText(monthLabel(base), Modifier.weight(1f), textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.titleSmall)
                    MotionIconButton(tapSound = true, onClick = { pick(base.plusMonths(1)) }, enabled = base < latest) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowForward, "Bulan berikutnya")
                    }
                }
            }
        },
    ) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            MotionTextButton(tapSound = true, onClick = { pick(current) }, enabled = current <= latest, modifier = Modifier.weight(1f)) {
                Text("Bulan ini", textAlign = TextAlign.Center)
            }
            MotionTextButton(tapSound = true, onClick = { picking = false }, modifier = Modifier.weight(1f)) {
                Text("Batal")
            }
        }
    }
}
