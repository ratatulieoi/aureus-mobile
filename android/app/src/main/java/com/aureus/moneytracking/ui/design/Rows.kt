package com.aureus.moneytracking.ui.design

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.Savings
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.Subscriptions
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.Work
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aureus.moneytracking.R
import com.aureus.moneytracking.contract.TRANSFER_CATEGORY
import com.aureus.moneytracking.contract.TRANSFER_FEE_CATEGORY

@Composable
fun ScreenHeader(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    showLogo: Boolean = false,
    actions: @Composable RowScope.() -> Unit = {},
) {
    PairedLine(
        modifier = modifier.heightIn(min = 56.dp),
        trailing = { Row(verticalAlignment = Alignment.CenterVertically, content = actions) },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (onBack != null) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Kembali")
                }
            } else if (showLogo) {
                AwanArt("aureus", Modifier.size(36.dp))
            }
            Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
        }
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        modifier = modifier.semantics { heading() },
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
    )
}

@Composable
fun LedgerRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    art: String? = null,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    longClickLabel: String? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val action = if (onClick == null) Modifier else Modifier.combinedClickable(
        role = Role.Button,
        onClick = onClick,
        onLongClick = onLongClick,
        onLongClickLabel = longClickLabel,
    )
    Column(modifier.fillMaxWidth()) {
        PairedLine(
            modifier = action.heightIn(min = 56.dp).padding(vertical = 8.dp),
            trailing = trailing,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (art != null) ArtBadge(art) else if (icon != null) {
                    Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
                }
                Column {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    if (!subtitle.isNullOrBlank()) {
                        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

// Measure the amount first. If the label would be squeezed, use the full next line for the amount.
@Composable
private fun PairedLine(
    modifier: Modifier,
    trailing: (@Composable () -> Unit)?,
    leading: @Composable () -> Unit,
) {
    Layout(
        modifier = modifier.fillMaxWidth(),
        content = {
            Box { leading() }
            Box { trailing?.invoke() }
        },
    ) { children, constraints ->
        val available = constraints.copy(minWidth = 0, minHeight = 0)
        val end = children[1].measure(available)
        val gap = if (end.width > 0) 12.dp.roundToPx() else 0
        val stack = end.width > 0 && end.width + gap + 8 * 16.sp.roundToPx() > available.maxWidth
        val room = if (stack) available.maxWidth else available.maxWidth - end.width - gap
        val start = children[0].measure(available.copy(maxWidth = room))
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else start.width + gap + end.width
        val height = if (stack) start.height + 4.dp.roundToPx() + end.height else maxOf(start.height, end.height)
        val actual = height.coerceIn(constraints.minHeight, constraints.maxHeight)
        layout(width, actual) {
            start.placeRelative(0, if (stack) 0 else (actual - start.height) / 2)
            end.placeRelative(width - end.width, if (stack) actual - end.height else (actual - end.height) / 2)
        }
    }
}

fun categoryIcon(category: String): ImageVector = when (category) {
    "Makanan & Minuman" -> Icons.Outlined.Restaurant
    "Transportasi" -> Icons.Outlined.DirectionsCar
    "Belanja" -> Icons.Outlined.ShoppingBag
    "Tagihan" -> Icons.Outlined.ReceiptLong
    "Kesehatan" -> Icons.Outlined.FavoriteBorder
    "Hiburan" -> Icons.Outlined.SportsEsports
    "Pendidikan" -> Icons.Outlined.School
    "Rumah Tangga" -> Icons.Outlined.Home
    "Komunikasi" -> Icons.Outlined.Phone
    "Langganan" -> Icons.Outlined.Subscriptions
    "Gaji" -> Icons.Outlined.AccountBalanceWallet
    "Bonus" -> Icons.Outlined.AutoAwesome
    "Penjualan" -> Icons.Outlined.Storefront
    "Investasi" -> Icons.Outlined.Savings
    "Freelance" -> Icons.Outlined.Work
    TRANSFER_CATEGORY -> Icons.Outlined.SwapHoriz
    TRANSFER_FEE_CATEGORY -> Icons.Outlined.Payments
    else -> Icons.Outlined.Category
}
