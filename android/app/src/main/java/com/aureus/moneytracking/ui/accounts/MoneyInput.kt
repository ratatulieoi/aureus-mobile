package com.aureus.moneytracking.ui.accounts

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import com.aureus.moneytracking.domain.AmountExpression
import com.aureus.moneytracking.domain.MAX_AMOUNT
import com.aureus.moneytracking.ui.design.RollingNumberField
import com.aureus.moneytracking.ui.design.rupiah

// Keep invalid pasted text visible rather than silently changing its value.
internal fun moneyInput(raw: String, allowZero: Boolean = false): Long? =
    if (raw.isNotEmpty() && raw.all { it in '0'..'9' }) AmountExpression.evaluate(raw, allowZero) else null

@Composable
internal fun RupiahField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    enabled: Boolean,
    allowZero: Boolean = false,
) {
    val invalid = value.isNotEmpty() && moneyInput(value, allowZero) == null
    val focus = LocalFocusManager.current
    RollingNumberField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth(),
        enabled = enabled,
        singleLine = true,
        label = { Text(label) },
        prefix = { Text("Rp") },
        isError = invalid,
        supportingText = {
            Text(
                if (invalid) "Isi angka dari ${if (allowZero) "0" else "1"} sampai ${rupiah(MAX_AMOUNT)}."
                else "Ketik angka saja. Titik ribuan muncul otomatis.",
            )
        },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
    )
}
