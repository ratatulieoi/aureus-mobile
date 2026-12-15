package com.aureus.moneytracking.ui.history

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aureus.moneytracking.ui.design.ArtBadge

@Composable
internal fun LedgerEntry(
    title: String, subtitle: String, art: String, first: Boolean = false, last: Boolean = false,
    modifier: Modifier = Modifier, onClick: () -> Unit, trailing: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(topStart = if (first) 21.dp else 0.dp, topEnd = if (first) 21.dp else 0.dp,
        bottomStart = if (last) 21.dp else 0.dp, bottomEnd = if (last) 21.dp else 0.dp)
    Column(modifier.fillMaxWidth().clip(shape).background(MaterialTheme.colorScheme.surface).padding(horizontal = 14.dp)) {
        Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 66.dp).padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ArtBadge(art, Modifier.size(41.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp))
                Text(subtitle, style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.15.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Box(Modifier.widthIn(max = 132.dp)) { trailing() }
        }
        if (!last) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}
