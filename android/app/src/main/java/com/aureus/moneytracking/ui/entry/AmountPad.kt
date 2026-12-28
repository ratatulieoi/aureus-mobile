package com.aureus.moneytracking.ui.entry

import android.view.KeyEvent as AndroidKey
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.remember
import com.aureus.moneytracking.ui.design.MotionIconButton
import com.aureus.moneytracking.ui.design.isNight
import com.aureus.moneytracking.ui.design.RollingText
import com.aureus.moneytracking.ui.design.motionClick
import com.aureus.moneytracking.ui.design.selectionColor
import com.aureus.moneytracking.ui.design.pressMotion
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.aureus.moneytracking.contract.TRANSFER_FEE_CATEGORY
import com.aureus.moneytracking.domain.AmountExpression
import com.aureus.moneytracking.ui.design.rupiah

private const val ERASE = "erase"
private const val CLEAR = "clear"
private val rows = listOf(
    listOf("1", "2", "3", "+"), listOf("4", "5", "6", "−"),
    listOf("7", "8", "9", "×"), listOf("0", "000", ERASE, "÷"),
)

internal fun KeyEvent.amountKey(): String? {
    if (type != KeyEventType.KeyDown || nativeKeyEvent.isCtrlPressed || nativeKeyEvent.isAltPressed) return null
    return when (nativeKeyEvent.keyCode) {
        AndroidKey.KEYCODE_DEL -> ERASE
        AndroidKey.KEYCODE_FORWARD_DEL -> CLEAR
        else -> nativeKeyEvent.unicodeChar.toChar().takeIf { it in "0123456789+-*/" }?.toString()
    }
}

internal fun editAmount(raw: String, key: String): String? = when (key) {
    ERASE -> raw.dropLast(1)
    CLEAR -> ""
    else -> AmountExpression.append(raw, key)
}

@Composable
internal fun AmountLine(
    raw: String,
    fee: Boolean,
    active: Boolean,
    enabled: Boolean,
    onSelect: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val result = AmountExpression.evaluate(raw, allowZero = fee)
    val expression = raw.any { !it.isDigit() }
    val label = if (fee) TRANSFER_FEE_CATEGORY else "Jumlah"
    val formatted = when {
        raw.isEmpty() -> rupiah(0L)
        result != null -> rupiah(result)
        else -> "Rp${AmountExpression.format(raw)}"
    }
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().then(if (fee) Modifier.background(colors.surfaceVariant, RoundedCornerShape(15.dp)) else Modifier), verticalAlignment = Alignment.CenterVertically) {
            Column(
                modifier.weight(1f).semantics { selected = active; contentDescription = label }
                    .motionClick(enabled = enabled, onClickLabel = "Ubah ${label.lowercase()}", onClick = onSelect)
                    .heightIn(min = 48.dp).padding(vertical = 4.dp)
                    // Reserve the clear button's space without leaving a dead tap area when empty.
                    .padding(start = if (fee) 6.dp else 48.dp, end = if (raw.isEmpty()) 48.dp else 0.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                // Keep the keypad steady when another thousands group shrinks the amount font.
                val lineHeight = if (fee) 0.dp else with(density) { 66.sp.toDp() }
                BoxWithConstraints(Modifier.fillMaxWidth().heightIn(min = lineHeight), contentAlignment = Alignment.Center) {
                    val text = AnnotatedString(if (fee) "Biaya $formatted" else formatted)
                    val preferred = if (fee) type.labelMedium else type.displayLarge.copy(
                        fontSize = 51.sp, lineHeight = 66.sp, letterSpacing = (-1.8).sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    val measured = textMeasurer.measure(text, preferred, softWrap = false, maxLines = 1)
                    val width = with(density) { (maxWidth - 4.dp).toPx().coerceAtLeast(1f) }
                    val minimumSize = if (fee) 12f else 16f
                    val scale = (width / measured.size.width.coerceAtLeast(1))
                        .coerceIn(minimumSize / preferred.fontSize.value, 1f)
                    // Keep large type readable. Amounts that still do not fit can scroll horizontally.
                    RollingText(
                        text = text, rollEnabled = enabled,
                        modifier = Modifier.horizontalScroll(rememberScrollState(), reverseScrolling = true)
                            .widthIn(min = maxWidth).testTag(if (fee) "entry.fee" else "entry.amount"),
                        style = preferred.copy(
                            fontSize = preferred.fontSize * scale,
                            lineHeight = preferred.lineHeight * scale,
                            letterSpacing = preferred.letterSpacing * scale,
                        ),
                        maxLines = 1, softWrap = false, textAlign = TextAlign.Center,
                        color = selectionColor(if (fee && active) colors.primary else colors.onSurface),
                    )
                }
                if (expression && result != null) RollingText(
                    AmountExpression.format(raw), Modifier.horizontalScroll(rememberScrollState(), reverseScrolling = true),
                    rollEnabled = enabled, maxLines = 1, softWrap = false,
                    style = type.bodySmall, color = colors.onSurfaceVariant,
                )
            }
            if (raw.isNotEmpty()) MotionIconButton(onClick = onClear, enabled = enabled, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Outlined.Clear, "Kosongkan ${label.lowercase()}")
            }
        }
        if (result == null && raw.isNotEmpty()) {
            val hint = when {
                !raw.last().isDigit() -> "Lanjutkan perhitungan."
                fee -> "Biaya harus berupa Rupiah bulat, minimal Rp0."
                else -> "Masukkan jumlah Rupiah bulat di atas Rp0."
            }
            Text(hint, color = if (!raw.last().isDigit()) colors.onSurfaceVariant else colors.error, style = type.bodySmall)
        }
    }
}

@Composable
internal fun AmountPad(enabled: Boolean, onKey: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val keyColor = if (isNight) colors.surfaceContainerHighest else colors.surfaceVariant
    val operatorColor = if (isNight) colors.onSecondaryContainer else colors.primary
    val operatorBorder = BorderStroke(1.dp, if (isNight) {
        operatorColor.copy(alpha = .3f).compositeOver(colors.outlineVariant)
    } else colors.outlineVariant)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        rows.forEach { row ->
            Row(Modifier.fillMaxWidth().weight(1f).heightIn(min = 48.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { key ->
                    val operator = key == row.last()
                    val source = remember { MutableInteractionSource() }
                    Surface(
                        onClick = { onKey(key) }, enabled = enabled, interactionSource = source,
                        modifier = (if (operator) Modifier.width(50.dp) else Modifier.weight(1f))
                            .pressMotion(source, enabled),
                        shape = RoundedCornerShape(15.dp),
                        border = if (operator) operatorBorder else null,
                        color = if (operator) colors.surfaceBright else keyColor,
                        contentColor = if (operator) operatorColor else colors.onSurface,
                    ) {
                        Box(Modifier.fillMaxHeight().heightIn(min = 48.dp).padding(vertical = 4.dp), contentAlignment = Alignment.Center) {
                            if (key == ERASE) Icon(Icons.AutoMirrored.Outlined.Backspace, "Hapus digit terakhir")
                            else Text(key, textAlign = TextAlign.Center, style = if (key == "000") MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold))
                        }
                    }
                }
            }
        }
    }
}
