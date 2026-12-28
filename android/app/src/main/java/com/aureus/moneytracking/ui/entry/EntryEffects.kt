package com.aureus.moneytracking.ui.entry

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.aureus.moneytracking.R
import com.aureus.moneytracking.ui.design.MotionIconButton
import com.aureus.moneytracking.ui.design.isNight
import com.aureus.moneytracking.ui.design.motionEnabled
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

// Only the painted pill expands. The label, ripple and radio target keep their full bounds.
@Composable
internal fun Modifier.magneticPill(selected: Boolean, color: Color): Modifier {
    val target = if (selected) 1f else 0f
    val width = if (motionEnabled()) animateFloatAsState(
        target, if (selected) spring(.5f, 620f) else tween(140), label = "Jenis transaksi",
    ) else null
    return drawBehind {
        val amount = width?.value ?: target
        if (amount <= 0f) return@drawBehind
        val inset = (1f - amount) * minOf(size.width * .18f, 18.dp.toPx())
        drawRoundRect(color, Offset(inset, 0f), Size(size.width - 2f * inset, size.height),
            CornerRadius(32.dp.toPx()), alpha = (amount * 1.5f).coerceAtMost(1f))
    }
}

@Composable
internal fun AccountName(
    source: String,
    destination: String,
    from: Boolean,
    stacked: Boolean,
    remaining: () -> Float,
    modifier: Modifier,
) {
    // Slide each name toward the arrow, then bring the opposite one in from that edge.
    // Announce only the new account, even while the previous name is sliding out.
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val departing by remember(remaining) { derivedStateOf { remaining() > .5f } }
    val actual = if (from) source else destination
    val shown = if (!departing) actual else if (from) destination else source
    Text(shown, modifier.clearAndSetSemantics { text = AnnotatedString(actual) }.clipToBounds().graphicsLayer {
        val distance = 1f - abs(remaining() * 2f - 1f)
        val towardCenter = if (from) distance else -distance
        alpha = 1f - distance * distance
        if (stacked) translationY = towardCenter * size.height
        else translationX = (if (rtl) -towardCenter else towardCenter) * minOf(size.width, 72.dp.toPx())
    }, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium)
}

@Composable
internal fun FavoriteButton(pinned: Boolean, enabled: Boolean, onToggle: (onAdded: () -> Unit) -> Unit) {
    val motion = motionEnabled()
    val scope = rememberCoroutineScope()
    val burst = remember { Animatable(1f) }
    MotionIconButton(onClick = {
        // Loading an existing favorite or matching a template as the user types is not a pin.
        onToggle {
            if (motion) scope.launch {
                burst.snapTo(0f)
                burst.animateTo(1f, tween(320, easing = LinearEasing))
            }
        }
    }, enabled = enabled, modifier = Modifier.semantics {
        contentDescription = if (pinned) "Lepas dari favorit" else "Tambahkan ke favorit"
    }) {
        Crossfade(pinned, animationSpec = tween(if (motion && !pinned) 120 else 0), label = "Favorit",
            modifier = Modifier.drawWithContent {
                val t = if (motion && pinned) burst.value else 1f
                if (t >= 1f) return@drawWithContent drawContent()
                val pulse = sin(PI * (t * 1.5f).coerceAtMost(1f)).toFloat()
                scale(1f + .22f * pulse) { this@drawWithContent.drawContent() }
                val radius = (11f + 7f * t).dp.toPx()
                repeat(6) { ray ->
                    rotate(15f + 60f * ray) {
                        drawLine(Color(0xFFFFB21C), center + Offset(radius, 0f),
                            center + Offset(radius + 3.dp.toPx() * (1f - t), 0f),
                            strokeWidth = 1.8.dp.toPx(), cap = StrokeCap.Round, alpha = 1f - t)
                    }
                }
            },
        ) { saved ->
            val tint = when {
                saved || !isNight -> Color.Unspecified
                enabled -> MaterialTheme.colorScheme.onSurface
                else -> LocalContentColor.current
            }
            Icon(painterResource(if (saved) R.drawable.glyph_starred else R.drawable.glyph_star), null, tint = tint)
        }
    }
}
