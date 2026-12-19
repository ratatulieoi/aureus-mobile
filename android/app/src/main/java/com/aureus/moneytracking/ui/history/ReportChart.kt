package com.aureus.moneytracking.ui.history

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aureus.moneytracking.contract.BudgetReport
import com.aureus.moneytracking.contract.CategorySummary
import com.aureus.moneytracking.contract.categoryLabel
import com.aureus.moneytracking.contract.TransactionType
import com.aureus.moneytracking.contract.TransactionType.EXPENSE
import com.aureus.moneytracking.ui.design.*
import com.aureus.moneytracking.ui.home.ShortDate
import java.math.BigInteger
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.atan2

private val palette = listOf(
    Color(0xFF3789DF), Color(0xFF56BB96), Color(0xFFFF8450), Color(0xFFFFBE50),
    Color(0xFF9D91D6), Color(0xFF47B6CA), Color(0xFFD1778F), Color(0xFF586DAB),
    Color(0xFF947157), Color(0xFFB3BD60), Color(0xFFEF9E5D), Color(0xFF629480),
)

@Composable
internal fun ReportChart(
    report: MonthReport, type: TransactionType, month: YearMonth, today: LocalDate,
    selection: String?, select: (String) -> Unit, switch: () -> Unit,
) {
    val groups = if (type == EXPENSE) report.spending else report.earnings
    val total = if (type == EXPENSE) report.expense else report.income
    val chosen = groups.firstOrNull { it.name == selection }
    val ends = remember(groups) {
        var sum = BigInteger.ZERO
        groups.map { sum += it.amount; 360.0 * sum.toDouble() / total.toDouble() }
    }
    val currentSelect = rememberUpdatedState(select)
    // Negative emphasis mutes an arc, positive emphasis widens it. Read frames only in draw.
    val emphasis = key(type, groups) {
        groups.map { group ->
            val target = when (chosen) { null -> 0f; group -> 1f; else -> -1f }
            animateFloatAsState(target, tween(200), label = "Kategori")
        }
    }
    val last = if (month == YearMonth.from(today)) today else month.atEndOfMonth()
    val amount = chosen?.amount ?: total
    val chartSize = (LocalConfiguration.current.screenWidthDp * .6f).coerceIn(215f, 269f).dp
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(Modifier.size(chartSize).revealPanel(type), contentAlignment = Alignment.Center) {
            Canvas(Modifier.matchParentSize().pointerInput(groups, selection) {
                detectTapGestures { tap ->
                    val delta = tap - Offset(size.width / 2f, size.height / 2f)
                    if (delta.getDistance() / size.width !in .35f.. .49f) return@detectTapGestures
                    val angle = (Math.toDegrees(atan2(delta.x.toDouble(), -delta.y.toDouble())) + 360) % 360
                    val index = ends.indexOfFirst { angle < it }
                    if (index >= 0) currentSelect.value(groups[index].name)
                }
            }) {
                val width = size.minDimension
                if (groups.isEmpty()) drawCircle(Color(0xFF95B5B4), width * .42f, style = Stroke(width * .105f))
                var start = 0f
                groups.forEachIndexed { index, _ ->
                    val end = ends[index].toFloat()
                    val gap = if (groups.size == 1) 0f else minOf(3.6f, (end - start) * .15f)
                    val level = emphasis[index].value
                    val color = palette[index % palette.size]
                    drawArc(
                        color = if (level >= 0f) color else lerp(color, Color(0xFFA6C6C2), -level),
                        startAngle = start - 90f + gap / 2, sweepAngle = end - start - gap, useCenter = false,
                        topLeft = Offset(width * .08f, width * .08f), size = Size(width * .84f, width * .84f),
                        style = Stroke(width * (.11f + .03f * level.coerceAtLeast(0f))),
                    )
                    start = end
                }
            }
            Column(Modifier.fillMaxSize(.69f).clip(CircleShape)
                .motionClick(onClickLabel = "Ganti jenis laporan", onClick = switch),
                verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Text(chosen?.name?.categoryLabel ?: type.label, Modifier.fillMaxWidth(.82f), style = MaterialTheme.typography.labelMedium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                MoneyText(amount, align = TextAlign.Center, style = if (rupiah(amount).length > 10)
                    MaterialTheme.typography.titleLarge.copy(fontSize = 15.75.sp) else
                        MaterialTheme.typography.titleLarge.copy(fontSize = (LocalConfiguration.current.screenWidthDp * .0546f).coerceIn(17.4f, 25.5f).sp))
                Text(if (chosen == null) "1–${last.format(ShortDate)}" else "${percentage(amount, total)} dari total",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
internal fun CategoryRank(
    index: Int, category: CategorySummary, total: BigInteger,
    expanded: Boolean, toggle: () -> Unit, drill: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val label = category.name.categoryLabel
    val source = remember { MutableInteractionSource() }
    Row(Modifier.fillMaxWidth().pressMotion(source)
        .selectable(expanded, source, LocalIndication.current, role = Role.Button, onClick = toggle)
        .heightIn(min = 57.dp).padding(horizontal = 15.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        Spacer(Modifier.size(12.dp).background(palette[index % palette.size], RoundedCornerShape(4.dp)))
        Column(Modifier.weight(1f).motionClick(onClickLabel = "Lihat di Riwayat", onClick = drill)
            .heightIn(min = 48.dp).padding(vertical = 5.dp), verticalArrangement = Arrangement.Center) {
            Text(label, Modifier.semantics { contentDescription = "$label, ${category.count} transaksi" },
                style = MaterialTheme.typography.titleSmall.copy(fontSize = 13.8.sp),
                color = if (expanded) colors.primary else Ink)
        }
        MoneyText(category.amount, Modifier.widthIn(max = 132.dp),
            style = MaterialTheme.typography.titleLarge.copy(fontSize = 14.7.sp),
            color = if (expanded) colors.primary else Ink)
        Text(percentage(category.amount, total), Modifier.widthIn(min = 36.dp),
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp), color = colors.onSurfaceVariant, textAlign = TextAlign.End)
        Icon(Icons.Outlined.ExpandMore, "Rincian $label", Modifier.size(14.dp).flipWhen(expanded))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BudgetGoal(budget: BudgetReport, open: () -> Unit) {
    val limit = budget.items.sumOf { it.budget.amount.toBigInteger() }
    val spent = budget.items.sumOf { it.spent }
    val left = limit - spent
    Column(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 24.dp).clip(RoundedCornerShape(18.dp))
        .background(MaterialTheme.colorScheme.surface).motionClick(onClick = open)
        .padding(horizontal = 17.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(11.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(when { limit.signum() == 0 -> "Atur anggaran"; left.signum() < 0 -> "Lewat anggaran"; else -> "Sisa anggaran" },
                Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            if (limit.signum() > 0) MoneyText(left.abs()) else Icon(Icons.Outlined.ChevronRight, null)
        }
        if (limit.signum() > 0) {
            val progress = animateFloatAsState((spent.toDouble() / limit.toDouble()).toFloat().coerceIn(0f, 1f),
                tween(240), label = "Anggaran terpakai")
            LinearProgressIndicator(
                progress = { progress.value },
                modifier = Modifier.fillMaxWidth().height(9.dp).clip(RoundedCornerShape(8.dp))
                    .semantics { contentDescription = "Anggaran terpakai" },
                color = Ink, trackColor = Color(0xFFD9E8E2),
            )
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("${percentage(spent, limit)} terpakai", style = MaterialTheme.typography.bodySmall)
                Text("dari ${rupiah(limit)}", style = MaterialTheme.typography.bodySmall)
            }
            if (budget.start.dayOfMonth != 1) Text("${budget.start.format(ShortDate)} – ${budget.endInclusive.format(ShortDate)}",
                style = MaterialTheme.typography.bodySmall)
        }
    }
}
