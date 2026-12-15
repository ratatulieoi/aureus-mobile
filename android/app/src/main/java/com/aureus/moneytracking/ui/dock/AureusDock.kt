package com.aureus.moneytracking.ui.dock

import android.os.Build
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.*
import com.aureus.moneytracking.ui.design.AwanArt
import com.aureus.moneytracking.ui.design.Ink
import com.aureus.moneytracking.ui.design.PageGutter
import com.aureus.moneytracking.ui.design.motionEnabled
import kotlin.math.abs
import kotlinx.coroutines.delay

enum class DockTab(val label: String, internal val art: String) {
    HOME("Beranda", "home"), HISTORY("Riwayat", "bill"), SUBSCRIPTIONS("Langganan", "svc-cycle"), REPORTS("Laporan", "chart"),
}

private val Rim = 4.dp
internal data class GlassSelection(val bounds: Rect, val lift: Float)

@Composable
fun AureusDockScaffold(
    selected: DockTab,
    onSelect: (DockTab) -> Unit,
    onAdd: () -> Unit,
    modifier: Modifier = Modifier,
    dynamicEffects: Boolean = true,
    content: @Composable (bottomPadding: Dp) -> Unit,
) {
    val motion = dynamicEffects && motionEnabled()
    val backdrop = rememberBackdrop()
    val safe = WindowInsets.safeDrawing.asPaddingValues()
    val direction = LocalLayoutDirection.current
    val density = LocalDensity.current
    val bottom = maxOf(safe.calculateBottomPadding(), 13.dp)
    val start = safe.calculateStartPadding(direction)
    val end = safe.calculateEndPadding(direction)
    val measurer = rememberTextMeasurer()
    val label = MaterialTheme.typography.labelSmall.copy(letterSpacing = (-.035).em, fontWeight = FontWeight.ExtraBold)
    BoxWithConstraints(modifier.fillMaxSize()) {
        val page = (maxWidth - start - end).coerceAtMost(402.dp)
        val narrow = page <= 360.dp
        val width = (page - PageGutter * 2).coerceAtLeast(0.dp)
        val buttonSize = if (narrow) 56.dp else 64.dp
        val gap = if (narrow) 5.dp else 8.dp
        val track = (width - buttonSize - gap - Rim * 2).coerceAtLeast(1.dp)
        val ideal = (page.value * .0293f).coerceIn(9.7f, 11.6f)
        val slots = remember(track, density, direction, label, measurer, ideal) {
            with(density) {
                dockSlots(track.toPx(), direction == LayoutDirection.Rtl, 48.dp.toPx(), 2.dp.toPx()) { tab, sp ->
                    val style = label.copy(fontSize = minOf(ideal, sp.toFloat()).sp)
                    measurer.measure(tab.label, style, maxLines = 1).size.width.toFloat()
                }
            }
        }
        val font = minOf(ideal, slots.fontSize.toFloat())
        val style = label.copy(fontSize = font.sp, lineHeight = 1.35.em)
        val icon = if (narrow) 23.dp else 27.dp
        val rowHeight = maxOf(buttonSize - Rim * 2, icon + 2.dp + with(density) { (font * 1.35f).sp.toDp() })
        val height = rowHeight * slots.rows + Rim * 2
        Box(Modifier.fillMaxSize().captureScreen(backdrop).background(MaterialTheme.colorScheme.surface)) {
            content(bottom + height + 11.dp)
        }
        Row(Modifier.align(Alignment.BottomCenter).padding(start = start, end = end, bottom = bottom).width(width),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(gap)) {
            DockTabs(selected, onSelect, slots, style, icon, motion, backdrop, Modifier.weight(1f).height(height))
            AddButton(onAdd, if (slots.rows == 1) height else buttonSize, motion, backdrop)
        }
    }
}

@Composable
private fun AddButton(add: () -> Unit, diameter: Dp, motion: Boolean, backdrop: Backdrop?) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val held = motion && pressed
    val lift by animateFloatAsState(if (held) 1f else 0f, spring(.48f, if (held) 480f else 220f), label = "Tambah")
    val wobble = if (held) {
        rememberInfiniteTransition(label = "Tekan").animateFloat(
            0f, 0f, infiniteRepeatable(keyframes {
                durationMillis = 1450
                0f at 0; 1f at 189; -.77f at 450; .6f at 740; -.45f at 1059; 0f at 1450
            }), label = "Lentur")
    } else null
    Box(Modifier.size(diameter).graphicsLayer {
        val wave = wobble?.value ?: 0f
        scaleX = 1f + .1f * lift + .08f * wave
        scaleY = 1f + .08f * lift - .09f * wave
        rotationZ = -5f * lift - 3f * wave
        translationY = -3.dp.toPx() * lift
    }.glass(backdrop).clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = add)
        .semantics { contentDescription = "Tambah transaksi" }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(31.dp).graphicsLayer { scaleX = 1f + .13f * lift; scaleY = scaleX; rotationZ = 15f * lift }) {
            val ink = Color(0xFF17384E)
            val x = Offset(size.width / 3f, 0f)
            val y = Offset(0f, size.height / 3f)
            drawLine(ink, center - x, center + x, size.width * 3.2f / 24f, StrokeCap.Round)
            drawLine(ink, center - y, center + y, size.width * 3.2f / 24f, StrokeCap.Round)
        }
    }
}

@Composable
private fun DockTabs(
    selected: DockTab, onSelect: (DockTab) -> Unit, slots: DockSlots, style: TextStyle, icon: Dp,
    motion: Boolean, backdrop: Backdrop?, modifier: Modifier,
) {
    var track by remember { mutableStateOf(IntSize.Zero) }
    val haptics = LocalHapticFeedback.current
    val tick = if (Build.VERSION.SDK_INT >= 34) HapticFeedbackType.SegmentTick else HapticFeedbackType.KeyboardTap
    val select by rememberUpdatedState(onSelect)
    var finger by remember(slots, selected) { mutableStateOf<Offset?>(null) }
    var speed by remember(slots, selected) { mutableFloatStateOf(0f) }
    val point = finger
    val active = point?.let(slots::tabAt) ?: selected
    val cell = slots.bounds(active)
    val held = motion && point != null && track.width > 0
    val target = if (held) {
        val radius = (track.height.toFloat() / slots.rows / track.width / 2).coerceAtMost(.5f)
        val x = point.x.coerceIn(radius, 1f - radius)
        Rect(x - radius, cell.top, x + radius, cell.bottom)
    } else cell
    val lens = if (motion) animateRectAsState(target, spring(if (held) .84f else .66f, if (held) 2500f else 600f,
        Rect(.001f, .001f, .001f, .001f)), label = "Lensa") else rememberUpdatedState(cell)
    LaunchedEffect(point) { if (speed != 0f) { delay(32); speed = 0f } }
    val stretch = animateFloatAsState(if (held) speed * .34f else 0f, spring(.31f, 1150f), label = "Regang")
    val lift = animateFloatAsState(if (held) 1f else 0f, tween(if (held) 125 else 235), label = "Kaca")
    val rim = with(LocalDensity.current) { Rim.toPx() }
    // Keep lens frames out of both the page capture and the static icon and label layer.
    Column(modifier.graphicsLayer().glass(backdrop, slots.rows) {
        val box = lens.value
        val scale = if (motion) 1f + stretch.value else 1f
        val halfWidth = box.width * track.width * scale / 2f
        val halfHeight = box.height * track.height / scale / 2f
        val x = rim + box.center.x * track.width
        val y = rim + box.center.y * track.height
        GlassSelection(Rect(x - halfWidth, y - halfHeight, x + halfWidth, y + halfHeight), if (motion) lift.value else 0f)
    }.graphicsLayer().padding(Rim).onSizeChanged { track = it }.selectableGroup()
        .pointerInput(slots, selected, haptics) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                fun position(p: Offset) = Offset(p.x / size.width.coerceAtLeast(1), p.y / size.height.coerceAtLeast(1))
                finger = position(down.position)
                var scrubbing = false
                var last = down
                try {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.singleOrNull { it.id == down.id } ?: break
                        if (change.isConsumed || event.changes.size > 1) break
                        if (!change.pressed) {
                            if (scrubbing) {
                                change.consume()
                                val tab = slots.tabAt(position(change.position))
                                if (tab != selected) select(tab)
                            }
                            break
                        }
                        val delta = change.position - down.position
                        if (!scrubbing && abs(delta.x) < 5.dp.toPx()) {
                            if (abs(delta.y) > viewConfiguration.touchSlop) break
                            continue
                        }
                        scrubbing = true
                        change.consume()
                        val next = position(change.position)
                        if (slots.tabAt(next) != finger?.let(slots::tabAt)) haptics.performHapticFeedback(tick)
                        val dt = (change.uptimeMillis - last.uptimeMillis).coerceIn(4L, 32L)
                        speed = (abs(change.position.x - last.position.x) / this.density / (dt * 1.45f)).coerceAtMost(1f)
                        finger = next
                        last = change
                    }
                } finally { finger = null; speed = 0f }
            }
        }) {
        TabRows(selected, slots, style, icon) { tab ->
            haptics.performHapticFeedback(tick)
            select(tab)
        }
    }
}

@Composable
private fun ColumnScope.TabRows(
    selected: DockTab, slots: DockSlots, style: TextStyle, icon: Dp, onSelect: (DockTab) -> Unit,
) {
    repeat(slots.rows) { row ->
        Row(Modifier.weight(1f)) {
            for (tab in slots.tabsIn(row)) {
                val current = tab == selected
                Column(Modifier.weight(slots.bounds(tab).width).fillMaxHeight()
                    .selectable(selected = current, interactionSource = null, indication = null, role = Role.Tab) {
                        if (!current) onSelect(tab)
                    }, horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(1.dp, Alignment.CenterVertically)) {
                    AwanArt(tab.art, Modifier.size(icon))
                    Text(AnnotatedString(tab.label), color = if (current) Color(0xFF102F48) else Ink,
                        maxLines = 1, softWrap = false, style = style,
                        fontWeight = if (current) FontWeight.ExtraBold else FontWeight.SemiBold)
                }
            }
        }
    }
}
