package com.aureus.moneytracking.ui.entry

import android.view.KeyEvent as AndroidKey
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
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
    listOf("1", "2", "3", "÷"), listOf("4", "5", "6", "×"),
    listOf("7", "8", "9", "−"), listOf("000", "0", ERASE, "+"),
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
    val result = AmountExpression.evaluate(raw, allowZero = fee)
    val expression = raw.any { !it.isDigit() }
    val label = if (fee) TRANSFER_FEE_CATEGORY else "Jumlah"
    val formatted = when {
        raw.isEmpty() -> rupiah(0L)
        result != null -> rupiah(result)
        expression -> "Rp…"
        else -> "Rp${AmountExpression.format(raw)}"
    }
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(
                modifier.weight(1f).semantics { selected = active }
                    .clickable(enabled = enabled, role = Role.Button, onClickLabel = "Ubah ${label.lowercase()}", onClick = onSelect)
                    .heightIn(min = 48.dp).padding(vertical = 4.dp),
            ) {
                Text(label, style = type.labelMedium, color = if (active) colors.primary else colors.onSurfaceVariant)
                if (expression) Text(AmountExpression.format(raw), style = type.bodyLarge, color = colors.onSurfaceVariant)
                Text(
                    // Compose 1.9.4 recomputes plain String semantics at the parent's max width.
                    text = AnnotatedString(formatted),
                    modifier = Modifier.testTag(if (fee) "entry.fee" else "entry.amount"),
                    style = when {
                        !active -> type.titleLarge
                        formatted.length > 14 -> type.headlineSmall
                        else -> type.headlineLarge
                    },
                    color = if (raw.isEmpty()) colors.onSurfaceVariant else colors.onSurface,
                )
            }
            if (active) IconButton(onClick = onClear, enabled = enabled && raw.isNotEmpty(), modifier = Modifier.size(48.dp)) {
                Icon(Icons.Outlined.Clear, "Kosongkan ${label.lowercase()}")
            }
        }
        HorizontalDivider(thickness = if (active) 2.dp else 1.dp, color = if (active) colors.primary else colors.outlineVariant)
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
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        rows.forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { key ->
                    val operator = key == row.last()
                    Surface(
                        onClick = { onKey(key) }, enabled = enabled,
                        modifier = Modifier.weight(1f), shape = MaterialTheme.shapes.small,
                        color = if (operator) colors.secondaryContainer else colors.surfaceContainer,
                        contentColor = if (operator) colors.onSecondaryContainer else colors.onSurface,
                    ) {
                        Box(Modifier.heightIn(min = 50.dp).padding(vertical = 4.dp), contentAlignment = Alignment.Center) {
                            if (key == ERASE) Icon(Icons.AutoMirrored.Outlined.Backspace, "Hapus digit terakhir")
                            else Text(key, textAlign = TextAlign.Center, style = if (key == "000") MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge)
                        }
                    }
                }
            }
        }
    }
}
