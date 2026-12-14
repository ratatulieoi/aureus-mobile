package com.aureus.moneytracking.ui.dock

import android.os.Build
import androidx.compose.animation.core.animateDpAsState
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

    internal val icon get() = when (this) {
        HOME -> Icons.Outlined.Home
        HISTORY -> Icons.AutoMirrored.Outlined.ReceiptLong
        SUBSCRIPTIONS -> Icons.Outlined.EventRepeat
        REPORTS -> Icons.Outlined.BarChart
    }
}

private val ButtonSize = 56.dp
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
    val margin = 10.dp
    val bottom = safe.calculateBottomPadding() + margin
    val start = safe.calculateStartPadding(direction)
    val end = safe.calculateEndPadding(direction)
    val fold = remember(selected, density, motion) { DockFold(with(density) { 48.dp.toPx() }) }
    val measurer = rememberTextMeasurer()
    val label = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.sp, fontWeight = FontWeight.SemiBold)
    BoxWithConstraints(modifier.fillMaxSize()) {
        val width = (maxWidth - start - end - margin * 2).coerceIn(0.dp, 540.dp)
        val track = (width - ButtonSize - Gap - Rim * 2).coerceAtLeast(1.dp)
        val slots = remember(track, density, direction, label, measurer) {
            with(density) {
                dockSlots(track.toPx(), direction == LayoutDirection.Rtl, 48.dp.toPx(), 8.dp.toPx()) { tab, sp ->
                    measurer.measure(tab.label, label.copy(fontSize = sp.sp), maxLines = 1).size.width.toFloat()
                }
            }
        }
        val largeType = with(density) { (slots.fontSize * 1.35f).sp.toDp().coerceAtLeast(16.dp) - 16.dp }
        val expanded = (if (slots.rows == 1) 60.dp else 52.dp) + largeType
        // Keep scroll extent fixed during a fold. Changing it can move the last row mid-gesture.
        val clearance = bottom + expanded * slots.rows + Rim * 2 + 8.dp
        Box(
            Modifier.fillMaxSize()
                .then(if (motion) Modifier.nestedScroll(fold) else Modifier)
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
                selected, onSelect, slots, expanded, motion, motion && fold.compact, backdrop,
                Modifier.weight(1f),
            )
            val colors = MaterialTheme.colorScheme
            IconButton(
                onClick = onAdd,
                modifier = Modifier.size(ButtonSize).shadow(7.dp, CircleShape)
                    .background(colors.primaryContainer, CircleShape)
                    .border(1.dp, Color.White.copy(alpha = .52f), CircleShape),
            ) {
                Icon(Icons.Outlined.Add, "Tambah transaksi", Modifier.size(30.dp), colors.onPrimaryContainer)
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
    compact: Boolean,
    backdrop: Backdrop?,
    modifier: Modifier,
) {
    val rowHeight = if (compact) expanded - (if (slots.rows == 1) 12.dp else 4.dp) else expanded
    val height = if (motion) {
        animateDpAsState(rowHeight, spring(.88f, 460f), label = "Dock height").value.coerceAtLeast(48.dp)
    } else rowHeight
    val haptics = LocalHapticFeedback.current
    val tick = if (Build.VERSION.SDK_INT >= 34) HapticFeedbackType.SegmentTick else HapticFeedbackType.KeyboardTap
    val select by rememberUpdatedState(onSelect)
    var drag by remember(slots, selected) { mutableStateOf<Offset?>(null) }
    val active = drag?.let(slots::tabAt) ?: selected
    val lens = if (motion) {
        // These are fractions, not pixels. A default half-pixel threshold would skip entire tabs.
        animateRectAsState(
            targetValue = slots.lens(active, drag),
            animationSpec = spring(.78f, 840f, Rect(.001f, .001f, .001f, .001f)),
            label = "Dock lens",
        )
    } else rememberUpdatedState(slots.bounds(active))
    val shape = if (slots.rows == 1) CircleShape else RoundedCornerShape(30.dp)
    val colors = MaterialTheme.colorScheme
    Column(
        modifier.height(height * slots.rows + Rim * 2)
            .shadow(9.dp, shape)
            .glass(backdrop, lens, colors, slots.rows, Rim)
            .padding(Rim)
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
                        Icon(tab.icon, null, Modifier.size(23.dp), colors.onSurface)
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
