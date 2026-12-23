package com.aureus.moneytracking.ui.design

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.floor

@Composable
internal fun RollingText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontWeight: FontWeight? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    textAlign: TextAlign? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    style: TextStyle = LocalTextStyle.current,
    autoSize: TextAutoSize? = null,
    rollEnabled: Boolean = true,
) = RollingText(
    AnnotatedString(text), modifier, style = style, color = color, fontSize = fontSize,
    fontWeight = fontWeight, letterSpacing = letterSpacing, textAlign = textAlign,
    lineHeight = lineHeight, overflow = overflow, softWrap = softWrap, maxLines = maxLines,
    autoSize = autoSize, rollEnabled = rollEnabled,
)

@Composable
internal fun RollingText(
    text: AnnotatedString,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontWeight: FontWeight? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    textAlign: TextAlign? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    style: TextStyle = LocalTextStyle.current,
    autoSize: TextAutoSize? = null,
    rollEnabled: Boolean = true,
) {
    val digits = rememberDigits(rollEnabled && '•' !in text)
    Text(
        text, modifier.then(digits?.drawing ?: Modifier), color = color, fontSize = fontSize,
        fontWeight = fontWeight, letterSpacing = letterSpacing, textAlign = textAlign,
        lineHeight = lineHeight, overflow = overflow, softWrap = softWrap, maxLines = maxLines,
        style = style, autoSize = autoSize, onTextLayout = { digits?.layout(it) },
    )
}

// Keep the native editor, including its selection, IME and scroll handling. Only its inner
// text viewport rolls, never the prefix, floating label, border or supporting text.
@Composable
internal fun RollingNumberField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    textStyle: TextStyle = LocalTextStyle.current,
    label: @Composable () -> Unit,
    placeholder: (@Composable () -> Unit)? = null,
    prefix: (@Composable () -> Unit)? = null,
    supportingText: (@Composable () -> Unit)? = null,
    isError: Boolean = false,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = true,
    shape: Shape = OutlinedTextFieldDefaults.shape,
) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val colors = OutlinedTextFieldDefaults.colors()
    val ink = when {
        textStyle.color.isSpecified -> textStyle.color
        !enabled -> colors.disabledTextColor
        isError -> colors.errorTextColor
        focused -> colors.focusedTextColor
        else -> colors.unfocusedTextColor
    }
    val labelInset = with(LocalDensity.current) { MaterialTheme.typography.bodySmall.lineHeight.toDp() / 2 }
    val digits = rememberDigits(enabled && singleLine && value.length <= 128 && value.all { it in '0'..'9' }, editing = true)
    BasicTextField(
        value, onValueChange,
        modifier = modifier.semantics(mergeDescendants = true) { if (isError) error("Nilai tidak valid.") }
            .padding(top = labelInset).defaultMinSize(OutlinedTextFieldDefaults.MinWidth, OutlinedTextFieldDefaults.MinHeight),
        enabled = enabled, singleLine = singleLine, interactionSource = source,
        textStyle = textStyle.copy(color = ink), visualTransformation = Thousands,
        cursorBrush = SolidColor(if (isError) colors.errorCursorColor else colors.cursorColor),
        keyboardOptions = keyboardOptions, keyboardActions = keyboardActions,
        onTextLayout = { digits?.layout(it) },
        decorationBox = { inner ->
            OutlinedTextFieldDefaults.DecorationBox(
                value = value, enabled = enabled, singleLine = singleLine, isError = isError,
                interactionSource = source, visualTransformation = Thousands,
                label = label, placeholder = placeholder, prefix = prefix, supportingText = supportingText,
                colors = colors, container = { OutlinedTextFieldDefaults.Container(enabled, isError, source, colors = colors, shape = shape) },
                innerTextField = { Box(digits?.drawing ?: Modifier, propagateMinConstraints = true) { inner() } },
            )
        },
    )
}

// The editor and its IME always see raw digits. Both sides of a separator map to
// the same insertion point, so selecting or backspacing never edits a dot.
private val Thousands = VisualTransformation { raw ->
    if (raw.length !in 4..128 || raw.any { it !in '0'..'9' }) {
        TransformedText(raw, OffsetMapping.Identity)
    } else {
        val grouped = groupDigits(raw.text)
        val forward = IntArray(raw.length + 1)
        val reverse = IntArray(grouped.length + 1)
        var digit = 0
        grouped.forEachIndexed { index, char ->
            if (char != '.') forward[++digit] = index + 1
            reverse[index + 1] = digit
        }
        TransformedText(AnnotatedString(grouped), object : OffsetMapping {
            override fun originalToTransformed(offset: Int) = forward[offset]
            override fun transformedToOriginal(offset: Int) = reverse[offset]
        })
    }
}

@Composable
private fun rememberDigits(enabled: Boolean, editing: Boolean = false): Digits? {
    // Dropping the group also cancels the frame clock and forgets the last visible amount.
    if (!enabled || !motionEnabled()) return null
    val scope = rememberCoroutineScope()
    val measurer = rememberTextMeasurer(cacheSize = 1)
    return remember(scope, measurer) { Digits(scope, measurer, editing) }
}

private val NumberRun = Regex("[0-9]+(?:\\.[0-9]+)*")
private val CenteredAmount = Regex("[^0-9]*Rp[ \u2009]*[0-9]+(?:\\.[0-9]{3})*")
private val Landing = CubicBezierEasing(.22f, .3f, .26f, 1f)

// Each decimal place travels along a continuous reel, including across 9 ↔ 0.
// Only the target text controls layout, editing and accessibility.
private class Cell(
    val from: Rect, val to: Rect, val start: Float?, val end: Float?, val initialAlpha: Float,
) {
    fun bounds(t: Float) = androidx.compose.ui.geometry.lerp(from, to, t)
    fun position(t: Float) = if (start != null && end != null) start + (end - start) * t else null
    fun opacity(t: Float) = initialAlpha + (1f - initialAlpha) * t
}

private class Digits(private val scope: CoroutineScope, private val measurer: TextMeasurer, private val editing: Boolean) {
    private var current: TextLayoutResult? = null
    private var reel: TextLayoutResult? = null
    private var cells = emptyMap<Int, Cell>()
    private val mask = Path()
    private var job: Job? = null
    private var progress by mutableFloatStateOf(1f)

    fun layout(next: TextLayoutResult) {
        val old = current
        current = next
        if (old == null) return
        val before = old.layoutInput.text.text
        val after = next.layoutInput.text.text
        if (before == after && old.size == next.size) return
        job?.cancel()
        // Retarget from the visible frame, not the previous key's final value. A centered
        // amount also moves its prefix and grouping marks as digit columns come and go.
        val centered = !editing && old.lineCount == 1 && next.lineCount == 1 &&
            next.layoutInput.style.textAlign == TextAlign.Center &&
            CenteredAmount.matches(before) && CenteredAmount.matches(after)
        cells = if (before == after) emptyMap() else changes(old, next, centered)
        progress = 1f
        if (cells.isEmpty()) return
        mask.rewind()
        val inset = if (editing) with(next.layoutInput.density) { 1.dp.toPx() } else 0f
        for (cell in cells.values) {
            val box = cell.to
            mask.addRect(Rect(box.left + inset, box.top, box.right - inset, box.bottom))
        }
        // Measure a single strip per type style. No text shaping or layout on animation frames.
        reel = measurer.measure("0123456789", next.layoutInput.style.copy(textAlign = TextAlign.Start),
            softWrap = false, maxLines = 1)
        progress = 0f
        job = scope.launch {
            val duration = when { editing -> 190; centered -> 320; else -> 380 }
            animate(0f, 1f, animationSpec = tween(duration, easing = Landing)) { value, _ -> progress = value }
            cells = emptyMap()
        }
    }

    private fun changes(old: TextLayoutResult, next: TextLayoutResult, centered: Boolean): Map<Int, Cell> = buildMap {
        val before = old.layoutInput.text.text
        val after = next.layoutInput.text.text
        val runs = NumberRun.findAll(before).toList()
        val shift = if (centered) Offset((next.size.width - old.size.width) / 2f,
            (next.size.height - old.size.height) / 2f) else Offset.Zero
        val frame = Snapshot.withoutReadObservation { progress }
        fun add(index: Int, prior: Int?, direction: Int, prefix: Boolean = false) {
            val active = prior?.let { cells[it] }
            val digit = after[index].digitToIntOrNull()
            val box = if (prefix) next.prefixBox(index) else next.visibleBox(index) ?: return
            val previous = prior?.let { if (prefix) old.prefixBox(it) else old.visibleBox(it) }
            if (active == null && prior != null && before[prior] == after[index] &&
                (!centered || previous?.translate(shift) == box)) return
            val origin = when {
                !centered -> box
                active != null -> active.bounds(frame).translate(shift)
                previous != null -> previous.translate(shift)
                else -> old.prefixBox(runs.first().range.first - 1).translate(shift).let { it.copy(left = it.right) }
            }
            val start = active?.position(frame) ?: prior?.let { before[it].digitToIntOrNull()?.toFloat() }
            val end = if (digit == null || start == null) null else {
                // Use the nearest copy of the target. Reversing mid-roll must not spin
                // the reel a full turn just to move back a fraction of one digit.
                val delta = (digit - start) % 10f
                start + when {
                    abs(delta) == 5f -> direction * 5f
                    delta > 5f -> delta - 10f
                    delta < -5f -> delta + 10f
                    else -> delta
                }
            }
            val alpha = active?.opacity(frame) ?: if (prior == null) 0f else 1f
            put(index, Cell(origin, box, start, end, alpha))
        }
        NumberRun.findAll(after).forEachIndexed { runIndex, run ->
            val prior = runs.getOrNull(runIndex)
            val a = prior?.value.orEmpty().replace(".", "")
            val b = run.value.replace(".", "")
            val direction = if (b.length < a.length || b.length == a.length && b < a) -1 else 1
            if (centered) add(run.range.first - 1, runs.first().range.first - 1, direction, prefix = true)
            // A native editor anchors its caret to the left. Elsewhere align units to units.
            if (editing) {
                val indices = prior?.range?.filter { before[it] != '.' }.orEmpty()
                var at = 0
                for (j in run.range) if (after[j] != '.') add(j, indices.getOrNull(at++), direction)
            } else {
                var i = prior?.range?.last ?: -1
                val first = prior?.range?.first ?: 0
                for (j in run.range.reversed()) {
                    if (after[j] == '.') {
                        if (centered) add(j, i.takeIf { it >= first && before[it] == '.' }, direction)
                        continue
                    }
                    if (i >= first && before[i] == '.') i--
                    add(j, i.takeIf { it >= first }, direction)
                    i--
                }
            }
        }
    }

    val drawing = Modifier.drawWithContent {
        val t = progress
        val next = current
        val strip = reel
        // A scrolled editor owns a private horizontal offset. Never guess at caret coordinates.
        if (t >= 1f || next == null || strip == null || (editing && next.size.width > size.width)) {
            drawContent()
        } else {
            clipPath(mask, ClipOp.Difference) { this@drawWithContent.drawContent() }
            for (cell in cells.values) {
                val box = cell.bounds(t)
                if (box.isEmpty) continue
                val position = cell.position(t)
                val alpha = cell.opacity(t)
                clipRect(box.left, box.top, box.right, box.bottom) {
                    if (position == null || cell.start == cell.end) {
                        glyph(next, cell.to, box, (1f - alpha) * .35f, alpha)
                    } else {
                        val base = floor(position).toInt()
                        val offset = position - base
                        val digit = (base % 10 + 10) % 10
                        glyph(strip, strip.getBoundingBox(digit), box, -offset, alpha)
                        if (offset > 0f) glyph(strip, strip.getBoundingBox((digit + 1) % 10), box, 1f - offset, alpha)
                    }
                }
            }
        }
    }
}

private fun TextLayoutResult.prefixBox(last: Int): Rect = getBoundingBox(last).copy(left = getLineLeft(0))

// Clip the source as well as the destination so a wrapped neighbour cannot enter the slot.
private fun DrawScope.glyph(layout: TextLayoutResult, source: Rect, target: Rect, dy: Float, alpha: Float) {
    if (source.isEmpty || alpha <= 0f) return
    translate(target.left, target.top + dy * target.height) {
        scale(target.width / source.width, target.height / source.height, Offset.Zero) {
            clipRect(0f, 0f, source.width, source.height) {
                drawText(layout, topLeft = -source.topLeft, alpha = alpha)
            }
        }
    }
}

private fun TextLayoutResult.visibleBox(offset: Int): Rect? {
    val line = getLineForOffset(offset)
    if (line >= lineCount || offset >= getLineEnd(line, visibleEnd = true)) return null
    return getBoundingBox(offset).takeUnless { it.isEmpty }
}
