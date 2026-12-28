package com.aureus.moneytracking.ui.dock

import android.os.Build
import android.os.SystemClock
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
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
import com.aureus.moneytracking.ui.design.isNight
import com.aureus.moneytracking.ui.design.motionEnabled
import com.aureus.moneytracking.ui.design.rememberTapSound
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
    onAdd: (AddMode) -> Unit,
    modifier: Modifier = Modifier,
    dynamicEffects: Boolean = true,
    enabled: Boolean = true,
    addMenu: @Composable () -> Unit = {},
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
        // A single row can lift into the rim. Two rows need clearance between them.
        val clearance = if (slots.rows == 1) 2.dp else 9.dp
        val rowHeight = maxOf(buttonSize - Rim * 2, icon + clearance + with(density) { (font * 1.35f).sp.toDp() })
        val height = rowHeight * slots.rows + Rim * 2
        Box(Modifier.fillMaxSize().captureScreen(backdrop).background(MaterialTheme.colorScheme.surface)) {
            content(bottom + height + 11.dp)
        }
        Row(Modifier.align(Alignment.BottomCenter).padding(start = start, end = end, bottom = bottom).width(width),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(gap)) {
            DockTabs(selected, onSelect, slots, style, icon, motion, enabled, backdrop, Modifier.weight(1f).height(height))
            Box {
                AddButton(onAdd, if (slots.rows == 1) height else buttonSize, motion, enabled, backdrop)
                addMenu()
            }
        }
    }
}

@Composable
private fun AddButton(add: (AddMode) -> Unit, diameter: Dp, motion: Boolean, enabled: Boolean, backdrop: Backdrop?) {
    val tap = rememberTapSound()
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
    Box(Modifier.size(diameter).combinedClickable(
        interactionSource = interaction, indication = null, role = Role.Button, enabled = enabled,
        onClickLabel = "Tambah transaksi", onClick = { tap(); add(AddMode.MANUAL) },
        onLongClickLabel = "Catat dengan suara", onLongClick = { tap(); add(AddMode.VOICE) },
    ).semantics { contentDescription = "Tambah transaksi" }.graphicsLayer {
        val wave = wobble?.value ?: 0f
        scaleX = 1f + .1f * lift + .08f * wave
        scaleY = 1f + .08f * lift - .09f * wave
        rotationZ = -5f * lift - 3f * wave
        translationY = -3.dp.toPx() * lift
    }.glass(backdrop), contentAlignment = Alignment.Center) {
        val plus = if (isNight) MaterialTheme.colorScheme.onPrimary else Color(0xFF17384E)
        Canvas(Modifier.size(31.dp).graphicsLayer { scaleX = 1f + .13f * lift; scaleY = scaleX; rotationZ = 15f * lift }) {
            val ink = plus.copy(alpha = if (enabled) 1f else .38f)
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
    motion: Boolean, enabled: Boolean, backdrop: Backdrop?, modifier: Modifier,
) {
    var track by remember { mutableStateOf(IntSize.Zero) }
    val haptics = LocalHapticFeedback.current
    val tick = if (Build.VERSION.SDK_INT >= 34) HapticFeedbackType.SegmentTick else HapticFeedbackType.KeyboardTap
    val select by rememberUpdatedState(onSelect)
    var finger by remember(slots, selected) { mutableStateOf<Offset?>(null) }
    var speed by remember(slots, selected) { mutableFloatStateOf(0f) }
    var scrubbing by remember(slots, selected) { mutableStateOf(false) }
    val point = finger
    val active = point?.let(slots::tabAt) ?: selected
    val cell = slots.bounds(active)
    val held = motion && point != null && track.width > 0
    val target = if (held) {
        val radius = (track.height.toFloat() / slots.rows / track.width / 2).coerceAtMost(.5f)
        val x = point.x.coerceIn(radius, 1f - radius)
        Rect(x - radius, cell.top, x + radius, cell.bottom)
    } else cell
    val tapStretch = remember(motion) { Animatable(0f) }
    val lens = if (motion) {
        // Sample the moving lens once per destination. A hold clears the glide origin so
        // release always uses its spring, even when it also changes the selected tab.
        var glideOrigin by remember { mutableStateOf<Pair<State<Rect>, Rect>?>(null) }
        val origin = remember(target, held) {
            if (held) null else glideOrigin?.let { (lens, destination) -> lens.value to destination }
        }
        val distance = origin?.let { (cell.center - it.first.center).getDistance().coerceAtMost(.82f) } ?: 0f
        val duration = 110 + (230 * distance).toInt()
        val threshold = Rect(.001f, .001f, .001f, .001f)
        val spec = when {
            origin == null -> spring(if (held) .80f else .72f, if (held) 1600f else 420f, threshold)
            origin.first == origin.second -> tween<Rect>(duration, easing = EaseInOut)
            else -> {
                // Carry velocity through a retarget. Critical damping covers ~98% in six time constants.
                val frequency = 6000f / duration
                spring(1f, frequency * frequency, threshold)
            }
        }
        LaunchedEffect(selected, held) {
            if (distance == 0f) {
                tapStretch.snapTo(0f)
            } else {
                // Start from the current shape on retaps, then squash and rebound as the lens lands.
                val peak = minOf(.10f + .30f * distance, distance)
                tapStretch.animateTo(0f, keyframes {
                    durationMillis = duration + 180
                    tapStretch.value at 0 using EaseInOut
                    peak at duration * 2 / 5 using EaseInOut
                    -peak * .28f at duration using EaseInOut
                    peak * .15f at duration + 90 using EaseInOut
                })
            }
        }
        val animated = animateRectAsState(target, spec, label = "Lensa")
        SideEffect { glideOrigin = if (held) null else animated to target }
        animated
    } else rememberUpdatedState(cell)
    LaunchedEffect(point) { if (speed != 0f) { delay(32); speed = 0f } }
    val stretch = animateFloatAsState(if (held) speed * .46f else 0f, spring(.28f, 930f), label = "Regang")
    val lift = animateFloatAsState(if (held) 1f else 0f, tween(if (held) 125 else 235), label = "Kaca")
    val zoom = if (motion && enabled) {
        animateFloatAsState(if (held && scrubbing) 1.14f else 1f, tween(if (scrubbing) 95 else 150), label = "Ikon")
    } else null
    val rim = with(LocalDensity.current) { Rim.toPx() }
    var origin by remember { mutableStateOf(Offset.Zero) }
    // Both draw passes use the animated, stretched glass, not the finger or tab bounds.
    val lensBounds = {
        val box = lens.value
        val wobble = if (motion && !held) tapStretch.value else 0f
        val scale = when {
            !motion -> 1f
            wobble == 0f -> 1f + stretch.value
            else -> {
                // Keep half the rim free on each side, including during the landing rebound.
                val room = minOf(box.left, 1f - box.right).coerceAtLeast(0f) * track.width
                val widen = (2f * room + rim) / (box.width * track.width)
                val squash = rim / (box.height * track.height + rim)
                1f + stretch.value + wobble.coerceIn(-squash, widen)
            }
        }
        val halfWidth = box.width * track.width * scale / 2f
        val halfHeight = box.height * track.height / scale / 2f
        val x = rim + box.center.x * track.width
        val y = rim + box.center.y * track.height
        Rect(x - halfWidth, y - halfHeight, x + halfWidth, y + halfHeight)
    }
    Column(modifier.onGloballyPositioned { origin = it.positionInRoot() }.graphicsLayer().glass(backdrop, slots.rows) {
        GlassSelection(lensBounds(), if (motion) lift.value else 0f)
    }.graphicsLayer().padding(Rim).onSizeChanged { track = it }.selectableGroup()
        .pointerInput(slots, selected, haptics, enabled) {
            if (!enabled) return@pointerInput
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                fun position(p: Offset) = Offset(p.x / size.width.coerceAtLeast(1), p.y / size.height.coerceAtLeast(1))
                val start = position(down.position)
                // A tap on another tab must never start the fast finger-following spring.
                if (slots.tabAt(start) == selected && slots.tabAt(lens.value.center) == selected) finger = start
                val holdAt = down.uptimeMillis + viewConfiguration.longPressTimeoutMillis
                var last = down
                try {
                    while (true) {
                        val event = if (finger == null) {
                            val remaining = holdAt - SystemClock.uptimeMillis()
                            withTimeoutOrNull(remaining) { awaitPointerEvent(PointerEventPass.Initial) }
                        } else awaitPointerEvent(PointerEventPass.Initial)
                        if (event == null) {
                            finger = start
                            continue
                        }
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
                            if (abs(delta.y) <= viewConfiguration.touchSlop) continue
                            if (slots.rows == 1) break
                        }
                        scrubbing = true
                        change.consume()
                        val next = position(change.position)
                        if (slots.tabAt(next) != slots.tabAt(finger ?: start)) haptics.performHapticFeedback(tick)
                        val dt = (change.uptimeMillis - last.uptimeMillis).coerceIn(4L, 32L)
                        speed = (abs(change.position.x - last.position.x) / this.density / (dt * 1.45f)).coerceAtMost(1f)
                        finger = next
                        last = change
                    }
                } finally { finger = null; speed = 0f; scrubbing = false }
            }
        }) {
        TabRows(selected, slots, style, icon, enabled, {
            val bounds = lensBounds()
            Rect(
                bounds.left + origin.x, bounds.top + origin.y,
                bounds.right + origin.x, bounds.bottom + origin.y,
            )
        }, zoom) { tab ->
            haptics.performHapticFeedback(tick)
            select(tab)
        }
    }
}

@Composable
private fun ColumnScope.TabRows(
    selected: DockTab, slots: DockSlots, style: TextStyle, icon: Dp, enabled: Boolean,
    lensInRoot: () -> Rect, zoom: State<Float>?, onSelect: (DockTab) -> Unit,
) {
    val activeLabel = if (isNight) Color(0xFFF5FAFF) else Color(0xFF102F48)
    val label = if (isNight) Color(0xFFD6E4F3) else Ink
    repeat(slots.rows) { row ->
        Row(Modifier.weight(1f)) {
            for (tab in slots.tabsIn(row)) {
                val current = tab == selected
                val cell = slots.bounds(tab)
                Column(Modifier.weight(cell.width).fillMaxHeight()
                    .selectable(selected = current, interactionSource = null, indication = null, enabled = enabled, role = Role.Tab) {
                        if (!current) onSelect(tab)
                    }, horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(1.dp, Alignment.CenterVertically)) {
                    AwanArt(tab.art, Modifier.size(icon).magnifyUnderGlass(lensInRoot, zoom))
                    Text(AnnotatedString(tab.label), color = if (current) activeLabel else label,
                        maxLines = 1, softWrap = false, style = style,
                        fontWeight = if (current) FontWeight.ExtraBold else FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun Modifier.magnifyUnderGlass(lensInRoot: () -> Rect, zoom: State<Float>?): Modifier {
    if (zoom == null) return this
    var origin by remember { mutableStateOf(Offset.Zero) }
    val mask = remember { Path() }
    return onGloballyPositioned { origin = it.positionInRoot() }.graphicsLayer().drawWithContent {
        val factor = zoom.value
        if (factor <= 1f) return@drawWithContent drawContent()
        val rootLens = lensInRoot()
        val pill = Rect(
            rootLens.left - origin.x, rootLens.top - origin.y,
            rootLens.right - origin.x, rootLens.bottom - origin.y,
        )
        if (pill.right <= 0f || pill.left >= size.width || pill.bottom <= 0f || pill.top >= size.height) {
            return@drawWithContent drawContent()
        }
        mask.rewind()
        mask.addRoundRect(RoundRect(pill, CornerRadius(pill.size.minDimension / 2f)))
        clipPath(mask, ClipOp.Difference) { this@drawWithContent.drawContent() }
        clipPath(mask) {
            // Clip the source before scaling as well as the destination. This keeps
            // pixels outside the visible glass from entering the magnified copy.
            scale(factor, pivot = pill.center) {
                clipPath(mask) { this@drawWithContent.drawContent() }
            }
        }
    }
}
