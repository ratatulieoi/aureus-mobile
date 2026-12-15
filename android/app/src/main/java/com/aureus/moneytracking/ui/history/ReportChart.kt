package com.aureus.moneytracking.ui.history

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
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
    val last = if (month == YearMonth.from(today)) today else month.atEndOfMonth()
    val amount = chosen?.amount ?: total
    Box(Modifier.fillMaxWidth().padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.size(242.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.matchParentSize().pointerInput(groups, selection) {
                detectTapGestures { tap ->
                    val delta = tap - Offset(size.width / 2f, size.height / 2f)
                    if (delta.getDistance() / size.width !in .34f.. .50f) return@detectTapGestures
                    val angle = (Math.toDegrees(atan2(delta.x.toDouble(), -delta.y.toDouble())) + 360) % 360
                    val index = ends.indexOfFirst { angle < it }
                    if (index >= 0) select(groups[index].name)
                }
            }) {
                val width = size.minDimension
                if (groups.isEmpty()) drawCircle(Color(0xFF95B5B4), width * .42f, style = Stroke(width * .105f))
                var start = 0f
                groups.forEachIndexed { index, group ->
                    val end = ends[index].toFloat()
                    val gap = if (groups.size == 1) 0f else minOf(3.6f, (end - start) * .15f)
                    val active = chosen == group
                    drawArc(
                        color = if (chosen == null || active) palette[index % palette.size] else Color(0xFFA6C6C2),
                        startAngle = start - 90f + gap / 2, sweepAngle = end - start - gap, useCenter = false,
                        topLeft = Offset(width * .08f, width * .08f), size = Size(width * .84f, width * .84f),
                        style = Stroke(width * if (active) .14f else .11f),
                    )
                    start = end
                }
            }
            Column(Modifier.fillMaxSize(.69f).clip(CircleShape)
                .clickable(role = Role.Button, onClickLabel = "Ganti jenis laporan", onClick = switch),
                verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Text(chosen?.name ?: type.label, Modifier.fillMaxWidth(.82f), style = MaterialTheme.typography.labelMedium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                MoneyText(amount, align = TextAlign.Center, style = if (rupiah(amount).length > 10)
                    MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge)
                Text(if (chosen == null) "1–${last.format(ShortDate)}" else "${percentage(amount, total)} dari total",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
internal fun CategoryRank(
    index: Int, category: CategorySummary, total: BigInteger, type: TransactionType,
    expanded: Boolean, toggle: () -> Unit, drill: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium)
        .background(if (expanded) colors.surface else Color.Transparent)
        .selectable(expanded, role = Role.Button, onClick = toggle)
        .heightIn(min = 56.dp).padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Spacer(Modifier.size(12.dp).background(palette[index % palette.size], CircleShape))
        Column(Modifier.weight(1f).clickable(role = Role.Button, onClickLabel = "Lihat di Riwayat", onClick = drill)
            .heightIn(min = 48.dp).padding(vertical = 5.dp), verticalArrangement = Arrangement.Center) {
            Text(category.name, style = MaterialTheme.typography.titleSmall)
            Text("${category.count} transaksi", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        Column(horizontalAlignment = Alignment.End, modifier = Modifier.widthIn(max = 148.dp)) {
            MoneyText(if (type == EXPENSE) -category.amount else category.amount, signed = type != EXPENSE,
                style = MaterialTheme.typography.titleSmall)
            Text(percentage(category.amount, total), style = MaterialTheme.typography.bodySmall)
        }
        Icon(if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
            "Rincian ${category.name}", Modifier.size(20.dp))
    }
}

@Composable
internal fun BudgetGoal(budget: BudgetReport, open: () -> Unit) {
    val limit = budget.items.sumOf { it.budget.amount.toBigInteger() }
    val spent = budget.items.sumOf { it.spent }
    val left = limit - spent
    Column(Modifier.fillMaxWidth().padding(top = 12.dp).clip(MaterialTheme.shapes.large)
        .background(Color(0xFFCCEDDA)).clickable(role = Role.Button, onClick = open).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(when { limit.signum() == 0 -> "Atur anggaran"; left.signum() < 0 -> "Lewat anggaran"; else -> "Sisa anggaran" },
                Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            if (limit.signum() > 0) MoneyText(left.abs()) else Icon(Icons.Outlined.ChevronRight, null)
        }
        if (limit.signum() > 0) {
            LinearProgressIndicator(
                progress = { (spent.toDouble() / limit.toDouble()).toFloat().coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Anggaran terpakai" },
                color = if (left.signum() < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary,
            )
            Text("${percentage(spent, limit)} terpakai dari ${rupiah(limit)}", style = MaterialTheme.typography.bodySmall)
            if (budget.start.dayOfMonth != 1) Text("${budget.start.format(ShortDate)} – ${budget.endInclusive.format(ShortDate)}",
                style = MaterialTheme.typography.bodySmall)
        }
    }
}
