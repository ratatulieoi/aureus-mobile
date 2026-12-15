package com.aureus.moneytracking.ui.history

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.YearMonth

@Composable
internal fun LedgerHeader(
    title: String, month: YearMonth?, current: YearMonth, onMonth: (YearMonth) -> Unit,
    onAll: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {},
) {
    val width = LocalConfiguration.current.screenWidthDp
    Row(Modifier.fillMaxWidth().padding(top = 22.dp, bottom = 12.dp).heightIn(min = 44.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, Modifier.weight(1f).semantics { heading() },
            style = MaterialTheme.typography.headlineMedium.copy(
                fontSize = (width * .0742f).coerceIn(23.25f, 30.3f).sp,
                lineHeight = (width * .0742f * 1.17f).coerceIn(27.2f, 35.45f).sp,
                letterSpacing = (-1.6).sp))
        Box(if (onAll != null) Modifier.background(Color(0xFFFDFDF9), RoundedCornerShape(16.dp)) else Modifier) {
            MonthControl(month, current, onMonth, onAll, compact = true)
        }
        actions()
    }
}
