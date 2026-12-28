package com.aureus.moneytracking.ui.home

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import com.aureus.moneytracking.platform.BackupFiles
import com.aureus.moneytracking.ui.AppActions
import com.aureus.moneytracking.ui.ScreenState
import com.aureus.moneytracking.ui.design.*
import java.math.BigInteger
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val weekdays = listOf("Sen", "Sel", "Rab", "Kam", "Jum", "Sab", "Min")
private val levels = listOf(0xFFE8F1F8, 0xFFD1EFDF, 0xFFA2EACA, 0xFF6AE6AE, 0xFF3CE593, 0xFF12ED7E).map { Color(it) }
private val levelInk = listOf(0xFF34516A, 0xFF174B3B, 0xFF123E30, 0xFF123E30, 0xFF103D2C, 0xFF0B3824).map { Color(it) }
private val nightLevels = listOf(0xFF273B50, 0xFF154338, 0xFF195844, 0xFF28694E, 0xFF46B786, 0xFF70E2A8).map { Color(it) }
private val nightLevelInk = listOf(0xFFBFD0E2, 0xFF9EE8CB, 0xFFBCF5D7, 0xFFE7FEF1, 0xFF061E1B, 0xFF092A1F).map { Color(it) }
private val firstMonth = YearMonth.of(1, 1)

@Composable
internal fun SummaryChart(state: ScreenState, actions: AppActions, data: HomeData, hidden: Boolean) {
    val night = isNight
    val streak = state.showStreak
    val rotation = animateFloatAsState(if (streak) 180f else 0f, tween(300), label = "Ganti grafik")
    val current = YearMonth.from(state.today)
    val last = (current.year - 1) * 12 + current.monthValue - 1
    val pager = key(current) { rememberPagerState(initialPage = last) { last + 1 } }
    val month = firstMonth.plusMonths(pager.currentPage.toLong())
    val scope = rememberCoroutineScope()
    val moving = motionEnabled()
    fun go(page: Int) {
        scope.launch { if (moving) pager.animateScrollToPage(page) else pager.scrollToPage(page) }
    }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(bottom = 11.dp)) {
        val cell = (maxWidth * .084f).coerceIn(28.dp, 33.dp)
        val rows = (month.atDay(1).dayOfWeek.value - 1 + month.lengthOfMonth() + 6) / 7
        // Both modes occupy the same space, including months that need six rows.
        val gridHeight = 8.dp + 32.dp + 20.dp + (cell + 4.dp) * rows + 11.dp + 4.dp
        Crossfade(streak, animationSpec = tween(160), label = "Ringkasan") { showStreak ->
            Column(Modifier.fillMaxWidth()) {
                if (showStreak) {
                    val days = remember(state.today, data.records, state.snapshot.checkIns) {
                        streakDays(state.today, data.records, state.snapshot.checkIns)
                    }
                    StreakCaption(state, actions, days, state.today in data.records) { go(last) }
                    Box(Modifier.padding(horizontal = PageGutter).padding(bottom = 4.dp)
                        .background(if (night) Mist.raised else Color(0xFFAED7F6), RoundedCornerShape(20.dp)).padding(bottom = 3.dp)) {
                        Column(Modifier.fillMaxWidth().background(if (night) MaterialTheme.colorScheme.surfaceContainer else HomePaper,
                            RoundedCornerShape(20.dp))
                            .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 8.dp)) {
                            CalendarHeader(month, pager, days, !state.busy, ::go)
                            HorizontalPager(pager, Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) { page ->
                                ActivityMonth(firstMonth.plusMonths(page.toLong()), state.today, data.records, state.snapshot.checkIns, cell)
                            }
                        }
                    }
                } else {
                    key(state.period, state.today, hidden) { WeekChart(state.today, data.spending, hidden, gridHeight) }
                }
            }
        }
        MotionIconButton(onClick = {
            actions.setShowStreak(!streak)
        }, enabled = !state.busy, modifier = Modifier.align(Alignment.TopEnd).padding(end = PageGutter - 10.dp).size(44.dp)) {
            Icon(Icons.Outlined.Repeat, if (streak) "Tampilkan pengeluaran minggu ini" else "Tampilkan streak",
                Modifier.size(16.dp).graphicsLayer { rotationZ = rotation.value }, tint = if (night) Color(0xFFB6D9FA) else Color(0xFF2E5879))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WeekChart(today: LocalDate, spending: List<BigInteger>, hidden: Boolean, gridHeight: Dp) {
    val colors = MaterialTheme.colorScheme
    val night = isNight
    val rim = if (night) Color(0xFF102841) else Color(0xFF183E5C)
    val guides = if (night) Color(0x6691BADF) else Color(0xFF60A4DC)
    val bar = if (night) Color(0xFF57ADFF) else Color(0xFF4099EB)
    val accent = if (night) Color(0xFFFFA563) else Color(0xFFFF933E)
    var focus by rememberSaveable { mutableIntStateOf(-1) }
    val monday = today.minusDays(today.dayOfWeek.value - 1L)
    val high = spending.max().coerceAtLeast(BigInteger.ONE)
    val tick = rememberSwitchSound()
    val label = if (focus == -1) "minggu ini" else monday.plusDays(focus.toLong()).format(ShortDate)
    val amount = if (hidden) "••••••" else rupiah(spending.getOrNull(focus) ?: spending.fold(BigInteger.ZERO, BigInteger::add))
    val moving = motionEnabled()
    val rise = remember { Animatable(if (moving) 0f else 1f) }
    val position = animateFloatAsState(if (focus == -1) .5f else focus.toFloat() / spending.lastIndex,
        tween(if (moving) 260 else 0), label = "Hari pengeluaran")
    val highlight = animateFloatAsState(if (focus == -1) 0f else 1f, tween(if (moving) 160 else 0), label = "Sorotan hari")
    LaunchedEffect(moving) { if (moving) rise.animateTo(1f, tween(320)) else rise.snapTo(1f) }
    Box(Modifier.fillMaxWidth().padding(horizontal = PageGutter + 28.dp).heightIn(min = 48.dp)
        .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }, contentAlignment = Alignment.Center) {
        // Follow the same day as the highlight, but slide only within the caption's free space.
        FlowRow(Modifier.layout { measurable, constraints ->
            val caption = measurable.measure(constraints)
            layout(constraints.maxWidth, caption.height) {
                caption.placeRelative(((constraints.maxWidth - caption.width) * position.value).roundToInt(), 0)
            }
        }, horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            maxItemsInEachRow = if (focus == -1) 2 else 1) {
            RollingText("Pengeluaran $label", style = MaterialTheme.typography.bodyMedium, fontSize = 13.5.sp, textAlign = TextAlign.Center)
            RollingText(amount, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
        }
    }
    Box(Modifier.fillMaxWidth().padding(top = 7.dp), contentAlignment = Alignment.Center) {
        val barHeight = gridHeight - 7.dp - 33.dp
        Canvas(Modifier.align(Alignment.TopCenter).fillMaxWidth(.8272f).height(barHeight)) {
            val dash = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()))
            for (y in listOf(0f, size.height / 2)) drawLine(guides, Offset(0f, y), Offset(size.width, y), 1.dp.toPx(), pathEffect = dash)
        }
        Row(Modifier.fillMaxWidth(.88f).drawBehind {
            if (highlight.value > 0f) {
                val column = size.width / spending.size
                val fraction = if (layoutDirection == LayoutDirection.Ltr) position.value else 1f - position.value
                val x = column / 2f + (size.width - column) * fraction
                val width = minOf(column * .88f, 54.dp.toPx())
                drawRoundRect(Color.White.copy(alpha = (if (night) .14f else .48f) * highlight.value), Offset(x - width / 2f, -4.dp.toPx()),
                    Size(width, barHeight.toPx() + 8.dp.toPx()), CornerRadius(12.dp.toPx()))
            }
        }) {
            spending.forEachIndexed { index, value ->
                val day = monday.plusDays(index.toLong())
                val active = focus == index
                val orange = active || (focus == -1 && day == today)
                val disabled = hidden || day > today
                val detail = when { day > today -> ", belum tiba"; hidden -> ""; else -> ", ${rupiah(value)}" }
                Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).semantics {
                    contentDescription = dateLabel(day) + detail
                    selected = active
                }.motionClick(enabled = !disabled) { tick(); focus = if (active) -1 else index },
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.fillMaxWidth(.52f).widthIn(max = 28.dp).height(barHeight), contentAlignment = Alignment.BottomCenter) {
                        if (disabled || value.signum() == 0) {
                            Spacer(Modifier.padding(bottom = 1.dp).fillMaxWidth(.55f).height(3.dp).background(if (night) colors.outline else rim))
                        } else {
                            val ratio = (value.toDouble() / high.toDouble()).toFloat()
                            val shape = RoundedCornerShape(8.dp, 8.dp, 4.dp, 4.dp)
                            val color = selectionColor(if (orange) accent else bar)
                            val shine = selectionColor(if (orange) Color(0xFFFFCC77) else Color(0xFF9EDAFF))
                            Box(Modifier.fillMaxWidth().height(maxOf(8.dp, barHeight * ratio)).graphicsLayer {
                                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(.5f, 1f)
                                scaleY = rise.value
                            }.clip(shape).background(if (ratio < .16f) color else shine).border(2.dp, rim, shape)
                                .padding(top = 5.dp)) { Spacer(Modifier.fillMaxSize().background(color, shape)) }
                        }
                    }
                    Box(Modifier.padding(top = 7.dp).heightIn(min = 26.dp).background(if (active) colors.onSurface else Color.Transparent,
                        RoundedCornerShape(12.dp)).padding(horizontal = 4.dp), contentAlignment = Alignment.Center) {
                        Text(weekdays[index], style = MaterialTheme.typography.titleSmall, fontSize = 13.sp, textAlign = TextAlign.Center,
                            fontWeight = FontWeight.ExtraBold, color = when {
                                active -> if (night) colors.surface else Color.White
                                disabled && day != today -> colors.onSurfaceVariant
                                else -> colors.onSurface
                            },
                            textDecoration = if (day == today) TextDecoration.Underline else null)
                    }
                }
            }
        }
    }
}

@Composable
private fun CalendarHeader(month: YearMonth, pager: PagerState, days: Int, enabled: Boolean, go: (Int) -> Unit) {
    val context = LocalContext.current
    val scope = key(days) { rememberCoroutineScope() }
    var sharing by remember(days) { mutableStateOf(false) }
    var failed by remember(days) { mutableStateOf(false) }
    fun share() {
        if (sharing || !enabled || days == 0) return
        sharing = true
        failed = false
        scope.launch {
            try {
                context.startActivity(BackupFiles(context).shareStreak(days))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                failed = true
            } finally {
                sharing = false
            }
        }
    }
    Row(Modifier.padding(start = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        RollingText(monthLabel(month), Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold,
            color = MaterialTheme.colorScheme.onSurface)
        MotionIconButton(onClick = ::share, enabled = days > 0 && !sharing && enabled,
            modifier = Modifier.size(36.dp, 32.dp), tapSound = true) {
            Icon(Icons.Outlined.Share, "Bagikan streak", Modifier.size(18.dp))
        }
        val previous = pager.currentPage > 0
        val next = pager.currentPage < pager.pageCount - 1
        MotionIconButton(tapSound = true, onClick = { go(pager.currentPage - 1) }, enabled = previous,
            modifier = Modifier.size(32.dp)) {
            Icon(Icons.Outlined.ChevronLeft, "Bulan sebelumnya", Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = if (previous) 1f else .28f))
        }
        MotionIconButton(tapSound = true, onClick = { go(pager.currentPage + 1) }, enabled = next,
            modifier = Modifier.size(32.dp)) {
            Icon(Icons.Outlined.ChevronRight, "Bulan berikutnya", Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = if (next) 1f else .28f))
        }
    }
    if (failed) InlineError("Streak belum bisa dibagikan. Coba lagi.")
}

private fun streakDays(today: LocalDate, records: Map<LocalDate, Int>, checks: Set<LocalDate>): Int {
    fun marked(day: LocalDate) = day in records || day in checks
    var day = if (marked(today)) today else today.minusDays(1)
    var count = 0
    while (marked(day)) { count++; day = day.minusDays(1) }
    return count
}

@Composable
private fun StreakCaption(state: ScreenState, actions: AppActions, days: Int, recorded: Boolean, reset: () -> Unit) {
    val today = state.today
    val night = isNight
    val checked = today in state.snapshot.checkIns
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = PageGutter + 28.dp),
        Arrangement.Center, Alignment.CenterVertically) {
        key(today) { StreakFlame(checked, recorded) }
        RollingText("$days hari beruntun", Modifier.padding(start = 5.dp).weight(1f, fill = false),
            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
        if (!recorded) {
            val source = remember { MutableInteractionSource() }
            IconToggleButton(checked, interactionSource = source, onCheckedChange = { value ->
                actions.write(if (value) "Hari ini ditandai" else "Tanda hari ini dihapus", onCommitted = reset) { generation ->
                    setCheckIn(today, value, generation)
                }
            }, enabled = !state.busy, modifier = Modifier.size(42.dp).pressMotion(source, !state.busy)) {
                AnimatedCheck(checked, Color(0xFF147458), Modifier.size(24.dp)
                    .semantics { contentDescription = "Tandai hari ini untuk streak" }
                    .background(if (night) Mist.raised else Color(0xFFE3F3FF), CircleShape)
                    .border(1.5.dp, selectionColor(when {
                        night -> if (checked) Mist.income.label else Mist.selectionBorder
                        checked -> Color(0xFF10533F)
                        else -> Color(0xFF5B95BF)
                    }), CircleShape), idleMark = if (night) Mist.link else Color(0xFF375E7E))
            }
        }
    }
}

@Composable
private fun ActivityMonth(month: YearMonth, today: LocalDate, records: Map<LocalDate, Int>, checks: Set<LocalDate>, cell: Dp) {
    val cells = if (isNight) nightLevels else levels
    val labels = if (isNight) nightLevelInk else levelInk
    val futureInk = if (isNight) MaterialTheme.colorScheme.outline else Color(0xFF8795A0)
    val offset = month.atDay(1).dayOfWeek.value - 1
    val rows = (offset + month.lengthOfMonth() + 6) / 7
    var tip by remember(month) { mutableStateOf<LocalDate?>(null) }
    LaunchedEffect(tip) { if (tip != null) { delay(2200); tip = null } }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth()) {
            for (name in weekdays) Box(Modifier.weight(1f).heightIn(min = 20.dp), contentAlignment = Alignment.Center) {
                Text(name, style = MaterialTheme.typography.labelSmall, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        repeat(rows) { week ->
            Row(Modifier.fillMaxWidth()) {
                repeat(7) { index ->
                    val number = week * 7 + index - offset + 1
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        if (number in 1..month.lengthOfMonth()) {
                            val date = month.atDay(number)
                            val count = records[date] ?: 0
                            val marked = count == 0 && date in checks
                            val level = count.coerceAtMost(5)
                            val future = date > today
                            val shape = RoundedCornerShape(9.dp)
                            val detail = "$count catatan"
                            Box(Modifier.size(cell).background(if (future) Color.Transparent else cells[level], shape)
                                .semantics { contentDescription = (if (date == today) "Hari ini, " else "") + dateLabel(date) + if (future) ", belum tiba" else ", $detail" + if (marked) ", sudah ditandai" else "" }
                                .motionClick(enabled = !future, tapSound = true) { tip = if (tip == date) null else date }, contentAlignment = Alignment.Center) {
                                Text(number.toString(), style = MaterialTheme.typography.titleSmall, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold,
                                    color = if (future) futureInk else labels[level])
                                if (marked || date == today) AnimatedCheck(marked, Color(0xFF155B4C),
                                    Modifier.align(Alignment.TopEnd).offset(2.dp, (-2).dp).size(11.dp))
                                if (tip == date) {
                                    val y = with(LocalDensity.current) { (-36).dp.roundToPx() }
                                    Popup(Alignment.TopCenter, IntOffset(0, y), onDismissRequest = { tip = null }) {
                                        RollingText(detail, Modifier.background(MaterialTheme.colorScheme.inverseSurface, RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 6.dp),
                                            style = MaterialTheme.typography.labelMedium, color = if (isNight) MaterialTheme.colorScheme.inverseOnSurface else Color.White)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
