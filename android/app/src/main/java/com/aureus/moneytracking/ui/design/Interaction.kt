package com.aureus.moneytracking.ui.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.material.ripple.RippleAlpha
import androidx.compose.material.ripple.createRippleModifierNode
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.RippleDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

// The feedback host owns the pool and checks its lifecycle. Taps never enter the commit flow.
internal class TapSound : () -> Unit {
    var play: (() -> Unit)? = null
    var switch: (() -> Unit)? = null
    override fun invoke() { play?.invoke() }
    val tick: () -> Unit = { switch?.invoke() }
}

internal val LocalTapSound = staticCompositionLocalOf<TapSound?> { null }

@Composable
internal fun rememberTapSound(): () -> Unit = LocalTapSound.current ?: {}

@Composable
internal fun rememberSwitchSound(): () -> Unit = LocalTapSound.current?.tick ?: {}

// Use motion for presses without tinting the entire control. Keep the other
// Material state layers, especially the focus indicator for keyboard navigation.
internal val controlRippleAlpha = RippleDefaults.RippleAlpha.run {
    RippleAlpha(draggedAlpha = draggedAlpha, focusedAlpha = focusedAlpha, hoveredAlpha = hoveredAlpha, pressedAlpha = 0f)
}

// Material buttons and controls with a custom background already have their own ripple.
internal fun Modifier.pressMotion(source: MutableInteractionSource, enabled: Boolean = true): Modifier =
    if (enabled) indication(source, MotionOnly) else this

private data object MotionOnly : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = PressNode(interactionSource, false)
}

// Pass a null interactionSource on ordinary rows so Foundation creates both lazily.
internal data object PressIndication : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = PressNode(interactionSource, true)
}

private class PressNode(private val source: InteractionSource, withRipple: Boolean) :
    DelegatingNode(), DrawModifierNode, CompositionLocalConsumerModifierNode {
    private val ripple = if (!withRipple) null else delegate(createRippleModifierNode(
        interactionSource = source, bounded = true, radius = Dp.Unspecified,
        color = { currentValueOf(LocalContentColor) }, rippleAlpha = { controlRippleAlpha },
    )) as? DrawModifierNode
    private var depth = Animatable(0f)

    override fun onAttach() {
        coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) {
            var animation: Job? = null
            var active: PressInteraction.Press? = null
            fun release(press: PressInteraction.Press, cancelled: Boolean) {
                if (press !== active) return
                active = null
                // A scrolling parent may deliver press and release together. Finish the dip
                // for a tap, but reverse immediately if scrolling cancelled the gesture.
                val down = animation
                if (cancelled) down?.cancel()
                animation = launch {
                    down?.join()
                    depth.animateTo(0f, spring(dampingRatio = .68f, stiffness = 720f))
                }
            }
            source.interactions.collect { event ->
                when (event) {
                    is PressInteraction.Press -> {
                        if (coroutineContext[MotionDurationScale]?.scaleFactor == 0f) return@collect
                        active = event
                        animation?.cancel()
                        animation = launch { depth.animateTo(1f, tween(70)) }
                    }
                    is PressInteraction.Release -> release(event.press, cancelled = false)
                    is PressInteraction.Cancel -> release(event.press, cancelled = true)
                }
            }
        }
    }

    override fun onDetach() { depth = Animatable(0f) }

    override fun ContentDrawScope.draw() {
        val content = this
        val rippleNode = ripple
        fun drawControl() {
            if (rippleNode == null) content.drawContent() else with(rippleNode) { content.draw() }
        }
        val amount = if (coroutineScope.coroutineContext[MotionDurationScale]?.scaleFactor == 0f) 0f else depth.value
        if (amount == 0f) return drawControl()
        // Cap travel on large controls. Only drawing changes, never the hit area.
        val x = minOf(.035f, 5.dp.toPx() / size.width.coerceAtLeast(1f))
        val y = minOf(.045f, 4.dp.toPx() / size.height.coerceAtLeast(1f))
        scale(1f - amount * x, 1f - amount * y) { drawControl() }
    }
}
