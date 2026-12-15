package com.aureus.moneytracking.ui.dock

import android.os.Build
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import com.aureus.moneytracking.ui.design.AwanArt
import com.aureus.moneytracking.ui.design.PageGutter
import androidx.compose.animation.core.animateRectAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.EventRepeat
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aureus.moneytracking.ui.design.motionEnabled

enum class DockTab(val label: String) {
    HOME("Beranda"), HISTORY("Riwayat"), SUBSCRIPTIONS("Langganan"), REPORTS("Laporan");

    internal val art get() = when (this) {
        HOME -> "home"
        HISTORY -> "bill"
        SUBSCRIPTIONS -> "svc-cycle"
        REPORTS -> "chart"
    }
}

private val Gap = 8.dp
private val Rim = 4.dp

/** Apply [content]'s bottom padding inside the scrollable, so rows pass behind the glass. */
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
    val backdrop = rememberBackdrop(motion)
    val safe = WindowInsets.safeDrawing.asPaddingValues()
    val direction = LocalLayoutDirection.current
    val density = LocalDensity.current
    val bottom = safe.calculateBottomPadding() + 10.dp
    val start = safe.calculateStartPadding(direction)
    val end = safe.calculateEndPadding(direction)
    val measurer = rememberTextMeasurer()
    val label = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.sp, fontWeight = FontWeight.SemiBold)
    BoxWithConstraints(modifier.fillMaxSize()) {
        val width = (maxWidth - start - end - PageGutter * 2).coerceIn(0.dp, 540.dp)
        val buttonSize = if (maxWidth < 365.dp) 56.dp else 64.dp
        val track = (width - buttonSize - Gap - Rim * 2).coerceAtLeast(1.dp)
        val slots = remember(track, density, direction, label, measurer) {
            with(density) {
                dockSlots(track.toPx(), direction == LayoutDirection.Rtl, 48.dp.toPx(), 4.dp.toPx()) { tab, sp ->
                    measurer.measure(tab.label, label.copy(fontSize = sp.sp), maxLines = 1).size.width.toFloat()
                }
            }
        }
        val largeType = with(density) { (slots.fontSize * 1.35f).sp.toDp().coerceAtLeast(16.dp) - 16.dp }
        val expanded = (if (slots.rows == 1) buttonSize - Rim * 2 else 52.dp) + largeType
        val clearance = bottom + expanded * slots.rows + Rim * 2 + 8.dp
        Box(
            Modifier.fillMaxSize()
                .captureScreen(backdrop)
                .background(MaterialTheme.colorScheme.surface),
        ) { content(clearance) }

        Row(
            Modifier.align(Alignment.BottomCenter)
                .padding(start = start, end = end, bottom = bottom)
                .width(width),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Gap),
        ) {
            DockTabs(
                selected, onSelect, slots, expanded, motion, backdrop,
                Modifier.weight(1f),
            )
            val interaction = remember { MutableInteractionSource() }
            val pressed by interaction.collectIsPressedAsState()
            val scale by animateFloatAsState(if (pressed && motion) .87f else 1f, spring(.44f, 520f), label = "Tambah")
            val plusLens = remember { mutableStateOf(Rect(0f, 0f, 1f, 1f)) }
            IconButton(
                onClick = onAdd, interactionSource = interaction,
                modifier = Modifier.size(if (slots.rows == 1) expanded + Rim * 2 else buttonSize)
                    .graphicsLayer { scaleX = scale; scaleY = scale; rotationZ = (1f - scale) * 55 }
                    .clip(CircleShape).glass(backdrop, plusLens, MaterialTheme.colorScheme, 1, 0.dp, add = true),
            ) {
                Icon(Icons.Outlined.Add, "Tambah transaksi", Modifier.size(34.dp), MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

@Composable
private fun DockTabs(
    selected: DockTab,
    onSelect: (DockTab) -> Unit,
    slots: DockSlots,
    expanded: Dp,
    motion: Boolean,
    backdrop: Backdrop?,
    modifier: Modifier,
) {
    val height = expanded
    var track by remember { mutableStateOf(IntSize.Zero) }
    val haptics = LocalHapticFeedback.current
    val tick = if (Build.VERSION.SDK_INT >= 34) HapticFeedbackType.SegmentTick else HapticFeedbackType.KeyboardTap
    val select by rememberUpdatedState(onSelect)
    var drag by remember(slots, selected) { mutableStateOf<Offset?>(null) }
    val active = drag?.let(slots::tabAt) ?: selected
    val lens = if (motion) {
        // These are fractions, not pixels. A default half-pixel threshold would skip entire tabs.
        animateRectAsState(
            targetValue = drag?.takeIf { track.width > 0 }?.let { point ->
                val cell = slots.bounds(active)
                val radius = (track.height.toFloat() / slots.rows / track.width / 2).coerceAtMost(.5f)
                val x = point.x.coerceIn(radius, 1f - radius)
                Rect(x - radius, cell.top, x + radius, cell.bottom)
            } ?: slots.bounds(active),
            animationSpec = spring(.78f, 840f, Rect(.001f, .001f, .001f, .001f)),
            label = "Dock lens",
        )
    } else rememberUpdatedState(slots.bounds(active))
    val shape = if (slots.rows == 1) CircleShape else RoundedCornerShape(30.dp)
    val colors = MaterialTheme.colorScheme
    Column(
        modifier.height(height * slots.rows + Rim * 2)
            .clip(shape)
            .glass(backdrop, lens, colors, slots.rows, Rim)
            .padding(Rim)
            .onSizeChanged { track = it }
            .selectableGroup()
            .pointerInput(slots, selected, haptics) {
                fun scrub(position: Offset) {
                    val point = Offset(position.x / size.width.coerceAtLeast(1), position.y / size.height.coerceAtLeast(1))
                    if (slots.tabAt(point) != (drag?.let(slots::tabAt) ?: selected)) {
                        haptics.performHapticFeedback(tick)
                    }
                    drag = point
                }
                detectHorizontalDragGestures(
                    onDragCancel = { drag = null },
                    onDragEnd = {
                        val destination = drag?.let(slots::tabAt)
                        drag = null
                        if (destination != null && destination != selected) select(destination)
                    },
                ) { change, _ -> scrub(change.position) }
            },
    ) {
        repeat(slots.rows) { row ->
            Row(Modifier.weight(1f)) {
                for (tab in slots.tabsIn(row)) {
                    val highlighted = tab == active
                    Column(
                        Modifier.weight(slots.bounds(tab).width).fillMaxHeight().clip(RoundedCornerShape(18.dp))
                            .selectable(selected = selected == tab, role = Role.Tab) {
                                if (selected != tab) {
                                    haptics.performHapticFeedback(tick)
                                    select(tab)
                                }
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        AwanArt(tab.art, Modifier.size(26.dp))
                        Text(
                            AnnotatedString(tab.label), color = colors.onSurface, maxLines = 1, softWrap = false,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (highlighted) FontWeight.SemiBold else FontWeight.Medium,
                            fontSize = slots.fontSize.sp, lineHeight = (slots.fontSize * 1.35f).sp, letterSpacing = 0.sp,
                        )
                    }
                }
            }
        }
    }
}
