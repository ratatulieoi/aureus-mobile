package com.aureus.moneytracking.ui.subscriptions

import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import com.aureus.moneytracking.contract.Subscription
import com.aureus.moneytracking.ui.design.Headings
import com.aureus.moneytracking.ui.design.Mist
import com.aureus.moneytracking.ui.design.isNight

internal val SubscriptionHeadingFont = Headings
internal val SubscriptionPaper: Color
    @Composable get() = if (isNight) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.surface

internal data class ServiceTone(val accent: Color, val card: Color)

@Composable
internal fun Subscription?.tone(): ServiceTone {
    val night = isNight
    val surface = MaterialTheme.colorScheme.surface
    // Repeat the badge color on the due date, without tinting the whole card brown or grey.
    fun tint(day: Color, accent: Color, card: Color = Mist.expense.fill) =
        if (night) ServiceTone(accent, card) else ServiceTone(day, surface)

    return when (this?.color?.substringBefore(' ')) {
        "bg-blue-200" -> tint(Color(0xFFACD6FF), Color(0xFF97D2FF), Color(0xFF193755))
        "bg-green-200" -> tint(Color(0xFF8DE3C6), Mist.income.label, Mist.income.fill)
        "bg-yellow-200" -> tint(Color(0xFFF9DD78), Color(0xFFFFDF88))
        "bg-purple-200" -> tint(Color(0xFFD6C4FF), Color(0xFFCAB9FF))
        "bg-pink-200" -> tint(Color(0xFFFFB6BB), Color(0xFFFFB4D4))
        else -> tint(Color(0xFFFFC582), Color(0xFFFFBB94))
    }
}

@Composable
internal fun Modifier.dimWhenDisabled(enabled: Boolean) = if (!enabled && isNight) alpha(.6f) else this

@Composable
internal fun subscriptionButtonColors() = if (isNight) ButtonDefaults.buttonColors() else ButtonDefaults.buttonColors(
    containerColor = MaterialTheme.colorScheme.onSurface, contentColor = SubscriptionPaper,
)
