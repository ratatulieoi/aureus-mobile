package com.aureus.moneytracking.ui.subscriptions

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.aureus.moneytracking.ui.design.AureusSheet
import com.aureus.moneytracking.ui.design.PrimaryButton

@Composable
internal fun AddButton(onClick: () -> Unit) {
    FilledTonalIconButton(onClick = onClick) {
        Icon(Icons.Outlined.Add, "Tambah langganan")
    }
}

@Composable
internal fun Note(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun EditorSheet(
    title: String,
    busy: Boolean,
    dirty: Boolean,
    valid: Boolean,
    close: () -> Unit,
    save: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    var discard by rememberSaveable { mutableStateOf(false) }
    AureusSheet(
        title = title,
        guardDismissal = dirty || busy,
        onDismiss = {
            if (!busy) {
                if (dirty) discard = true else close()
            }
        },
        footer = {
            PrimaryButton(if (busy) "Menyimpan…" else "Simpan", onClick = save, enabled = valid && !busy)
        },
        content = content,
    )
    if (discard) {
        ConfirmRemoval(
            title = "Buang perubahan?",
            detail = "Perubahan belum disimpan.",
            confirmLabel = "Buang",
            busy = busy,
            dismiss = { discard = false },
            confirm = close,
        )
    }
}

@Composable
internal fun ConfirmRemoval(
    title: String,
    detail: String,
    busy: Boolean,
    dismiss: () -> Unit,
    confirmLabel: String = "Hapus",
    confirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = { if (!busy) dismiss() },
        title = { Text(title) },
        text = { Text(detail, Modifier.verticalScroll(rememberScrollState())) },
        dismissButton = { TextButton(onClick = dismiss, enabled = !busy) { Text("Batal") } },
        confirmButton = {
            TextButton(
                onClick = confirm,
                enabled = !busy,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) { Text(confirmLabel) }
        },
    )
}
