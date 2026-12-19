package com.aureus.moneytracking.ui.design

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp

@Composable
internal fun PreferenceSwitch(label: String, checked: Boolean, enabled: Boolean, change: (Boolean) -> Unit) {
    val offset by animateDpAsState(if (checked) 19.dp else 0.dp, label = label)
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp)
        .toggleable(checked, null, PressIndication, enabled, Role.Switch, onValueChange = change)
        .padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
        Box(Modifier.size(46.dp, 27.dp).background(if (checked) Color(0xFF197357) else Color(0xFF8497A2), CircleShape).padding(3.dp)) {
            Box(Modifier.offset { IntOffset(offset.roundToPx(), 0) }.size(21.dp).background(Color.White, CircleShape))
        }
    }
}
