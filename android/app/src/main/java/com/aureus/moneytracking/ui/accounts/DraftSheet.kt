package com.aureus.moneytracking.ui.accounts

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.aureus.moneytracking.ui.design.AureusSheet
import com.aureus.moneytracking.ui.design.PrimaryButton
import com.aureus.moneytracking.ui.design.RemoveButton

@Composable
internal fun DraftSheet(
    title: String,
    dirty: Boolean,
    busy: Boolean,
    canSave: Boolean,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
    onDelete: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    var discard by rememberSaveable { mutableStateOf(false) }
    AureusSheet(
        title = title,
        modifier = Modifier.imePadding(),
        guardDismissal = dirty || busy,
        onDismiss = {
            if (!busy) {
                if (dirty) discard = true else onDismiss()
            }
        },
        footer = {
            PrimaryButton("Simpan", onSave, enabled = !busy && canSave && !discard)
            if (onDelete != null) RemoveButton(!busy, onDelete)
        },
        content = content,
    )
    if (discard) {
        AlertDialog(
            onDismissRequest = { discard = false },
            title = { Text("Buang perubahan?") },
            text = { Text("Perubahan belum disimpan.") },
            dismissButton = { TextButton(onClick = { discard = false }) { Text("Lanjutkan mengisi") } },
            confirmButton = {
                TextButton(onClick = onDismiss, enabled = !busy) {
                    Text("Buang", color = MaterialTheme.colorScheme.error)
                }
            },
        )
    }
}
