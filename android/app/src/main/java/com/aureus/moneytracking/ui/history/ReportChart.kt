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
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.core.content.edit
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.*
import android.content.Context
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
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
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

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
    val colors = MaterialTheme.colorScheme
    val night = isNight
    val captionColor = if (night) colors.onSurfaceVariant else LocalContentColor.current
    val mutedSlice = if (night) colors.outlineVariant else Color(0xFFC7DCD7)
    val emptyRing = if (night) colors.outlineVariant else Color(0xFF95B5B4)
    val context = LocalContext.current
    val display = remember(context) { context.getSharedPreferences("display", Context.MODE_PRIVATE) }
    var threeD by remember(display) { mutableStateOf(display.getBoolean("report3D", true)) }
    val tick = rememberSwitchSound()
    val moving = motionEnabled()
    val depth by animateFloatAsState(if (threeD) 1f else 0f, tween(if (moving) 260 else 0), label = "Dimensi")
    val ends = remember(groups) {
        var sum = BigInteger.ZERO
        groups.map { sum += it.amount; if (total.signum() == 0) 0f else (360.0 * sum.toDouble() / total.toDouble()).toFloat() }
    }
    val emphasis = key(type, groups) {
        groups.map { group ->
            val target = when (chosen) { null -> 0f; group -> 1f; else -> -1f }
            animateFloatAsState(target, tween(if (moving) 200 else 0), label = "Kategori")
        }
    }
    val last = if (month == YearMonth.from(today)) today else month.atEndOfMonth()
    val amount = chosen?.amount ?: total
    val chartSize = with(LocalDensity.current) {
        (LocalWindowInfo.current.containerSize.width.toDp() * .66f).coerceIn(215.dp, 280.dp)
    }
    val caption: @Composable () -> Unit = {
        Text(chosen?.name?.categoryLabel ?: type.label, style = MaterialTheme.typography.labelMedium, color = captionColor,
            maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        MoneyText(amount, align = TextAlign.Center, style = MaterialTheme.typography.titleLarge.copy(
            fontSize = if (rupiah(amount).length > 10) 15.75.sp else 21.sp))
        RollingText(if (chosen == null) "1–${last.format(ShortDate)}" else "${percentage(amount, total)} dari total",
            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
    }
    val outside = LocalDensity.current.fontScale > 1.25f || rupiah(amount).length > 16
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.align(Alignment.End)
                .motionClick(onClickLabel = if (threeD) "Beralih ke 2D" else "Beralih ke 3D") {
                    tick()
                    threeD = !threeD
                    display.edit { putBoolean("report3D", threeD) }
                }
                .sizeIn(minWidth = 48.dp, minHeight = 48.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.background(if (night) colors.secondaryContainer else Ink, RoundedCornerShape(8.dp))
                .sizeIn(minWidth = 30.dp, minHeight = 24.dp).padding(horizontal = 5.dp, vertical = 2.dp),
                contentAlignment = Alignment.Center) {
                Text(if (threeD) "3D" else "2D", color = if (night) colors.onSecondaryContainer else Color.White,
                    style = MaterialTheme.typography.labelSmall)
            }
        }
        Box(Modifier.size(chartSize).revealPanel(type), contentAlignment = Alignment.Center) {
            val currentSelect = rememberUpdatedState(select)
            // Use the same projected arcs for drawing and input, including the lifted slice and gaps.
            fun geometry(width: Float) = ends.mapIndexed { index, end ->
                val start = ends.getOrNull(index - 1) ?: 0f
                val gap = if (ends.size == 1) 0f else minOf(3.6f, (end - start) * .15f)
                val level = emphasis[index].value
                val lift = level.coerceAtLeast(0f)
                val mid = Math.toRadians(((start + end) / 2f - 90f).toDouble())
                val offset = Offset(cos(mid).toFloat(), sin(mid).toFloat() * (1f - .18f * depth)) * (width * .025f * lift)
                val color = lerp(palette[index % palette.size], mutedSlice, (-level).coerceAtLeast(0f) * .72f)
                RingSlice(index, start + gap / 2, end - start - gap, color, offset - Offset(0f, width * .022f * lift), lift)
            }.sortedBy { it.lift }
            Canvas(Modifier.matchParentSize().pointerInput(groups, type, moving) {
                detectTapGestures { point ->
                    val width = size.width.toFloat()
                    val slices = geometry(width).asReversed()
                    val layers = (depth * width * .048f).roundToInt()
                    for (layer in 0..layers) {
                        val local = point - Offset(width / 2, width / 2 + layer - layers * .5f)
                        val hit = slices.firstOrNull { it.contains(local, width, depth) } ?: continue
                        currentSelect.value(groups[hit.index].name)
                        return@detectTapGestures
                    }
                }
            }) {
                val width = size.minDimension
                val slices = geometry(width)
                val layers = (depth * width * .048f).roundToInt()
                if (slices.isEmpty()) drawCircle(emptyRing, width * .41f, style = Stroke(width * .115f))
                for (layer in layers downTo 0) {
                    val shade = if (layer == 0) 0f else .16f + .25f * layer / layers
                    for (slice in slices) {
                        val origin = center + slice.offset + Offset(0f, layer - layers * .5f)
                        scale(1f, 1f - .18f * depth, origin) {
                            val radius = .41f * width
                            drawArc(lerp(slice.color, Ink, shade), slice.start - 90f, slice.sweep, false,
                                origin - Offset(radius, radius), Size(radius * 2, radius * 2),
                                style = Stroke(slice.thickness(width)))
                        }
                    }
                }
            }
            Column(Modifier.fillMaxSize(.51f).clip(CircleShape)
                .motionClick(onClickLabel = "Ganti jenis laporan", onClick = switch),
                verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                if (outside) Text(type.label, style = MaterialTheme.typography.labelMedium, color = captionColor, textAlign = TextAlign.Center)
                else caption()
            }
        }
        if (outside) caption()
    }
}

private class RingSlice(
    val index: Int, val start: Float, val sweep: Float, val color: Color, val offset: Offset, val lift: Float,
) {
    fun thickness(width: Float) = width * (.115f + .016f * lift)

    fun contains(point: Offset, width: Float, depth: Float): Boolean {
        val local = point - offset
        val flat = Offset(local.x, local.y / (1f - .18f * depth))
        if (abs(flat.getDistance() - width * .41f) > thickness(width) / 2) return false
        val angle = (Math.toDegrees(atan2(flat.x.toDouble(), -flat.y.toDouble())) + 360) % 360
        return angle >= start && angle < start + sweep
    }
}

@Composable
internal fun CategoryRank(
    index: Int, category: CategorySummary, total: BigInteger,
    expanded: Boolean, toggle: () -> Unit, drill: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val label = category.name.categoryLabel
    val rankColor = if (expanded) colors.primary else colors.onSurface
    val source = remember { MutableInteractionSource() }
    Row(Modifier.fillMaxWidth().pressMotion(source)
        .selectable(expanded, source, LocalIndication.current, role = Role.Button, onClick = toggle)
        .heightIn(min = 57.dp).padding(horizontal = 15.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        Spacer(Modifier.size(12.dp).background(palette[index % palette.size], RoundedCornerShape(4.dp)))
        Column(Modifier.weight(1f).motionClick(onClickLabel = "Lihat di Riwayat", onClick = drill)
            .heightIn(min = 48.dp).padding(vertical = 5.dp), verticalArrangement = Arrangement.Center) {
            Text(label, Modifier.semantics { contentDescription = "$label, ${category.count} transaksi" },
                style = MaterialTheme.typography.titleSmall.copy(fontSize = 13.8.sp), color = rankColor)
        }
        MoneyText(category.amount, Modifier.widthIn(max = 132.dp),
            style = MaterialTheme.typography.titleLarge.copy(fontSize = 14.7.sp), color = rankColor)
        RollingText(percentage(category.amount, total), Modifier.widthIn(min = 36.dp),
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp), color = colors.onSurfaceVariant, textAlign = TextAlign.End)
        Icon(Icons.Outlined.ExpandMore, "Rincian $label", Modifier.size(14.dp).flipWhen(expanded),
            tint = if (isNight) colors.onSurfaceVariant else LocalContentColor.current)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BudgetGoal(budget: BudgetReport, open: () -> Unit) {
    val limit = budget.items.sumOf { it.budget.amount.toBigInteger() }
    val spent = budget.items.sumOf { it.spent }
    val left = limit - spent
    val colors = MaterialTheme.colorScheme
    val night = isNight
    val detailColor = if (night) colors.onSurfaceVariant else LocalContentColor.current
    Column(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 24.dp).clip(RoundedCornerShape(18.dp))
        .background(ledgerPanel).motionClick(onClick = open)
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
                color = when {
                    !night -> Ink
                    left.signum() < 0 -> colors.error
                    else -> colors.tertiary
                },
                trackColor = if (night) colors.outlineVariant else Color(0xFFD9E8E2),
            )
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                RollingText("${percentage(spent, limit)} terpakai", style = MaterialTheme.typography.bodySmall, color = detailColor)
                RollingText("dari ${rupiah(limit)}", style = MaterialTheme.typography.bodySmall, color = detailColor)
            }
            if (budget.start.dayOfMonth != 1) Text("${budget.start.format(ShortDate)} – ${budget.endInclusive.format(ShortDate)}",
                style = MaterialTheme.typography.bodySmall, color = detailColor)
        }
    }
}
