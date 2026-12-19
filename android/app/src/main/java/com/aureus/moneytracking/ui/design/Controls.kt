package com.aureus.moneytracking.ui.design

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import com.aureus.moneytracking.R
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val source = remember { MutableInteractionSource() }
    Button(
        onClick = onClick,
        interactionSource = source,
        modifier = modifier.fillMaxWidth().heightIn(min = 48.dp).pressMotion(source, enabled),
        enabled = enabled,
        shape = MaterialTheme.shapes.medium,
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.onSurface,
            contentColor = MaterialTheme.colorScheme.surface,
        ),
    ) {
        Text(AnnotatedString(text), textAlign = TextAlign.Center)
    }
}

@Composable
internal fun RemoveButton(enabled: Boolean, onDelete: () -> Unit, modifier: Modifier = Modifier) {
    MotionTextButton(onClick = onDelete, enabled = enabled, tapSound = true, modifier = modifier.fillMaxWidth().heightIn(min = 48.dp),
        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
        Icon(painterResource(R.drawable.glyph_trash), null, Modifier.size(17.dp))
        Text("Hapus", Modifier.padding(start = 8.dp))
    }
}

@Composable
fun VoiceButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    listening: Boolean = false,
    enabled: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    val source = remember { MutableInteractionSource() }
    val tap = rememberTapSound()
    FilledIconButton(
        onClick = { tap(); onClick() },
        interactionSource = source,
        modifier = modifier.size(48.dp).pressMotion(source, enabled).semantics {
            if (listening) stateDescription = "Sedang mendengarkan"
        },
        enabled = enabled,
        colors = IconButtonDefaults.filledIconButtonColors(
            containerColor = if (listening) colors.primaryContainer else colors.secondaryContainer,
            contentColor = if (listening) colors.onPrimaryContainer else colors.onSecondaryContainer,
        ),
    ) {
        if (listening) {
            Icon(Icons.Outlined.Stop, contentDescription = "Berhenti mendengarkan")
        } else {
            Icon(Icons.Outlined.Mic, contentDescription = "Catat dengan suara")
        }
    }
}

@Composable
fun InlineError(
    message: String,
    modifier: Modifier = Modifier,
    onRetry: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(Icons.Outlined.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error)
        Column {
            Text(message, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error)
            if (onRetry != null) MotionTextButton(onClick = onRetry, tapSound = true) { Text("Coba lagi") }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AureusSheet(
    title: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    guardDismissal: Boolean = false,
    footer: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val guarded by rememberUpdatedState(guardDismissal)
    val dismiss by rememberUpdatedState(onDismiss)
    val sheet = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { target ->
            // Keep a dirty form visible behind the caller's discard confirmation.
            if (guarded && target == SheetValue.Hidden) {
                dismiss()
                false
            } else true
        },
    )
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = modifier,
        sheetState = sheet,
        dragHandle = null,
        scrimColor = androidx.compose.ui.graphics.Color(0x65081A2B),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = PageGutter)) {
            Column(
                modifier = Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState())
                    .padding(bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ScreenHeader(title, Modifier.padding(top = 9.dp)) {
                    MotionIconButton(onClick = onDismiss, tapSound = true) {
                        Icon(painterResource(R.drawable.glyph_close), contentDescription = "Tutup")
                    }
                }
                content()
            }
            footer()
            Spacer(Modifier.height(12.dp))
        }
    }
}
