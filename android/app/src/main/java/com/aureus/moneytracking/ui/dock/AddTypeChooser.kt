package com.aureus.moneytracking.ui.dock

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.aureus.moneytracking.R
import com.aureus.moneytracking.contract.TransactionType.*
import com.aureus.moneytracking.ui.EntryRequest
import com.aureus.moneytracking.ui.design.AwanArt
import com.aureus.moneytracking.ui.design.Mist
import com.aureus.moneytracking.ui.design.flowColors
import com.aureus.moneytracking.ui.design.isNight
import com.aureus.moneytracking.ui.design.motionClick
import com.aureus.moneytracking.ui.design.motionEnabled
import com.aureus.moneytracking.ui.entry.label

enum class AddMode { MANUAL, VOICE }

@Composable
internal fun AddTypeChooser(mode: AddMode, onDismiss: () -> Unit, onChoose: (EntryRequest.New) -> Unit) {
    // Read the host window's insets before entering the popup's separate window.
    val window = LocalWindowInfo.current.containerSize
    val safe = WindowInsets.safeDrawing
    val direction = LocalLayoutDirection.current
    val density = LocalDensity.current
    val gap = with(density) { 10.dp.roundToPx() }
    val bounds = IntRect(
        safe.getLeft(density, direction) + gap, safe.getTop(density) + gap,
        window.width - safe.getRight(density, direction) - gap, window.height - safe.getBottom(density) - gap,
    )
    if (bounds.isEmpty) return
    val position = remember(bounds, gap) { AddMenuPosition(bounds, gap) }
    val largeText = density.fontScale > 1.4f
    val width = minOf(with(density) { bounds.width.toDp() }, if (largeText) 304.dp else 252.dp)
    val voice = mode == AddMode.VOICE
    Popup(
        popupPositionProvider = position, onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true),
    ) {
        Surface(
            Modifier.width(width).heightIn(max = with(density) { position.maxHeight.toDp() })
                .expandFromAdd().semantics { dismiss("Tutup") { onDismiss(); true } },
            shape = MaterialTheme.shapes.large, shadowElevation = 6.dp,
            color = if (isNight) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.surface,
            border = if (isNight) BorderStroke(.6.dp, Color(0xFF3E5775)) else null,
        ) {
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    if (voice) "Catat dengan suara" else "Catat manual",
                    Modifier.padding(horizontal = 8.dp, vertical = 2.dp).semantics { heading() },
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                AddOptions(voice, showArt = !largeText && width >= 232.dp, onChoose = onChoose)
            }
        }
    }
}

private class AddMenuPosition(private val bounds: IntRect, private val gap: Int) : PopupPositionProvider {
    var maxHeight by mutableIntStateOf(bounds.height)
        private set

    override fun calculatePosition(
        anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize,
    ): IntOffset {
        val x = if (layoutDirection == LayoutDirection.Ltr) anchorBounds.right - popupContentSize.width else anchorBounds.left
        val bottom = minOf(anchorBounds.top - gap, bounds.bottom)
        // Scroll above the button. In a very short window, keep at least a button-sized viewport.
        maxHeight = maxOf(bottom - bounds.top, anchorBounds.height).coerceAtMost(bounds.height)
        return IntOffset(
            x.coerceIn(bounds.left, maxOf(bounds.left, bounds.right - popupContentSize.width)),
            (bottom - popupContentSize.height).coerceAtLeast(bounds.top),
        )
    }
}

@Composable
private fun AddOptions(voice: Boolean, showArt: Boolean, onChoose: (EntryRequest.New) -> Unit) {
    val night = isNight
    val colors = MaterialTheme.colorScheme
    val badge = if (night) colors.surface.copy(alpha = .64f) else Color.White.copy(alpha = .65f)
    for (type in listOf(EXPENSE, INCOME, TRANSFER)) {
        val useMic = voice && type != TRANSFER
        val art = when (type) {
            EXPENSE -> "flow-out"
            INCOME -> "flow-in"
            TRANSFER -> "transfer"
        }
        val flow = if (type == TRANSFER) null else flowColors(type == INCOME)
        val tint = flow?.fill ?: if (night) Mist.transferTab.first else colors.secondaryContainer
        val accent = if (night) flow?.label ?: Mist.transferTab.second else LocalContentColor.current
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(MaterialTheme.shapes.medium).background(tint)
                .motionClick(onClickLabel = if (useMic) "Catat dengan suara" else "Buka formulir manual") {
                    onChoose(EntryRequest.New(type, voice = useMic))
                }.padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showArt) AwanArt(art, Modifier.size(32.dp))
            Column(Modifier.weight(1f)) {
                Text(type.label, style = MaterialTheme.typography.labelLarge, color = accent)
                if (voice && !useMic) Text("Isi manual", style = MaterialTheme.typography.bodySmall)
            }
            Icon(
                painterResource(if (useMic) R.drawable.glyph_mic else R.drawable.glyph_edit), null,
                Modifier.size(28.dp).background(badge, CircleShape).padding(6.dp), tint = accent,
            )
        }
    }
}

@Composable
private fun Modifier.expandFromAdd(): Modifier {
    if (!motionEnabled()) return this
    val end = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1f else 0f
    val progress = remember { Animatable(0f) }
    LaunchedEffect(progress) {
        progress.animateTo(1f, tween(170, easing = LinearOutSlowInEasing))
    }
    return graphicsLayer {
        val remaining = 1f - progress.value
        transformOrigin = TransformOrigin(end, 1f)
        scaleX = 1f - .06f * remaining
        scaleY = scaleX
        translationY = 6.dp.toPx() * remaining
        alpha = progress.value
    }
}
