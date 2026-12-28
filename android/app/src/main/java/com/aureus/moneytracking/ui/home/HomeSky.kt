package com.aureus.moneytracking.ui.home

import androidx.compose.ui.res.painterResource
import com.aureus.moneytracking.R

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.aureus.moneytracking.ui.AppActions
import com.aureus.moneytracking.ui.Page
import com.aureus.moneytracking.ui.ScreenState
import com.aureus.moneytracking.ui.design.*
import kotlin.random.Random

@Composable
internal fun HomeSky(state: ScreenState, actions: AppActions, data: HomeData, seed: Int, hidden: Boolean, onHide: () -> Unit) {
    val compact = LocalConfiguration.current.screenHeightDp <= 805
    val animate = state.snapshot.cloudMotion && motionEnabled()
    val night = isNight
    val ink = MaterialTheme.colorScheme.onSurface
    CompositionLocalProvider(LocalContentColor provides ink) {
        BoxWithConstraints(Modifier.fillMaxWidth().skyBackground().windowInsetsPadding(
            WindowInsets.safeDrawing.only(WindowInsetsSides.Top)).clipToBounds()) {
            val narrow = maxWidth < 365.dp
            val width = maxWidth.value
            val tight = maxWidth < 324.dp * LocalDensity.current.fontScale
            val skyUnit = (maxWidth / 390).coerceIn(.86.dp, 1.16.dp)
            AwanArt("sky-ridge", Modifier.offset(skyUnit * -6, skyUnit * 82).size(skyUnit * 113.4f, skyUnit * 37.4f))
            CloudStrip(seed, "pwp", 60, 28000, animate, Modifier.offset(y = 8.dp))
            CloudStrip(seed + 1, "wpp", 78, 36000, animate, Modifier.align(Alignment.BottomStart).offset(y = (-137).dp))
            AwanArt("bank", Modifier.align(Alignment.BottomStart).offset(y = 1.dp).fillMaxWidth().height(156.dp))
            Column(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().padding(start = PageGutter, end = PageGutter - 9.dp, top = if (compact) 8.dp else 13.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("Aureus", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.ExtraBold, letterSpacing = (-.057).em, fontSize = if (narrow) 21.sp else 23.sp)
                    MotionIconButton(onClick = { actions.open(Page.STORAGE) }, modifier = Modifier.size(44.dp)) {
                        Icon(painterResource(R.drawable.glyph_folder), "Penyimpanan lokal", Modifier.size(20.dp))
                    }
                    Spacer(Modifier.width(5.dp))
                    val update = state.update.available != null
                    MotionIconButton(onClick = { actions.open(Page.SETTINGS) }, modifier = Modifier.size(44.dp)) {
                        Box(Modifier.size(30.dp), contentAlignment = Alignment.Center) {
                            val label = buildString {
                                append("Pengaturan")
                                if (data.uncategorized > 0) append(", ${data.uncategorized} transaksi tanpa kategori")
                                if (update) append(", pembaruan tersedia")
                            }
                            Icon(painterResource(R.drawable.glyph_gear), label, Modifier.size(20.dp))
                            if (update || data.uncategorized > 0) Box(Modifier.align(Alignment.TopEnd).size(10.dp)
                                .background(if (night) Color(0xFF122142) else Color.White, CircleShape)
                                .padding(1.dp).background(if (night) Color(0xFFFF6272) else Color(0xFFDC2638), CircleShape))
                        }
                    }
                }
                Spacer(Modifier.height(if (compact) 2.dp else 6.dp))
                // Keep the sun beside the period, out of both the settings and balance hit targets.
                val inset = skyUnit * 43
                val reserved = inset + 24.dp
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Box(Modifier.align(Alignment.CenterEnd).padding(end = inset - 24.dp)) {
                        SunToggle(skyUnit)
                    }
                    AwanArt("sky-ridge", Modifier.align(Alignment.CenterEnd)
                        .offset(skyUnit * 5, skyUnit * 15.4f).size(skyUnit * 124.2f, skyUnit * 40.8f)
                        .graphicsLayer { scaleX = -1f })
                    HomePeriodControl(state.period, state.today, hidden, onHide, actions::setPeriod,
                        Modifier.padding(start = if (tight) 0.dp else reserved, end = reserved))
                }
                val net = data.summary.income - data.summary.expense
                val formatted = if (hidden) "" else rupiah(net, signed = true)
                val digits = formatted.substringAfter("Rp")
                val amount = buildAnnotatedString {
                    if (hidden) append("••••••••") else {
                        withStyle(SpanStyle(fontSize = .58.em, baselineShift = BaselineShift(.4f), letterSpacing = (-.045).em)) {
                            append(formatted.substringBefore("Rp") + "Rp ")
                        }
                        append(digits)
                    }
                }
                Box(Modifier.fillMaxWidth().zIndex(1f).motionClick(onClickLabel = "Lihat saldo akun") { actions.open(Page.ACCOUNTS) }
                    .semantics { contentDescription = "Selisih ${homePeriodLabel(state.period)}" }
                    .heightIn(min = 44.dp).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                    val length = if (hidden) amount.length else digits.length + if (net.signum() == 0) 0 else 1
                    val fit = width * minOf(.126f, 1.22f / length)
                    val maxSize = minOf(if (!hidden && digits.length > 13) 36f else 58f, fit).coerceAtLeast(16f)
                    RollingText(amount, style = MaterialTheme.typography.displayLarge.copy(color = ink, fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-.057).em, textAlign = TextAlign.Center, lineHeight = 1.18.em), maxLines = 1,
                        autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = maxSize.sp))
                }
                Box(Modifier.fillMaxWidth().height(4.dp)) {
                    CloudStrip(seed + 2, "wwww", 42, 43000, animate, Modifier.offset(y = (-27).dp).wrapContentHeight(Alignment.Top, unbounded = true))
                }
                SummaryChart(state, actions, data, hidden)
            }
        }
    }
}

private data class Cloud(val art: String, val x: Float, val y: Float, val width: Float, val height: Float, val flip: Boolean)

private fun clouds(seed: Int, shapes: String, height: Int): List<Cloud> {
    val random = Random(seed)
    val offset = random.nextInt(390)
    val slot = 390f / shapes.length
    return shapes.mapIndexed { index, shape ->
        val puff = shape == 'p'
        val scale = (if (puff) .55f else .38f) + random.nextFloat() * .27f
        val width = (if (puff) 106 else 83) * scale
        val h = (if (puff) 37 else 18) * scale
        val x = index * slot + 9 + random.nextFloat() * (slot - width - 18)
        val y = 2 + random.nextFloat() * (height - h - 4)
        Cloud(if (puff) "sky-puff" else "sky-wisp", (x + offset) % 390, y, width, h, random.nextBoolean())
    }
}

@Composable
private fun CloudStrip(seed: Int, shapes: String, height: Int, duration: Int, animate: Boolean, modifier: Modifier) {
    val layer = remember(seed) { clouds(seed, shapes, height) }
    val phase = if (animate) rememberInfiniteTransition(label = shapes).animateFloat(0f, 1f,
        infiniteRepeatable(tween(duration, easing = LinearEasing)), label = "Cloud drift") else null
    BoxWithConstraints(modifier.fillMaxWidth().height(height.dp).clipToBounds()) {
        val unit = maxWidth / 390
        // A second copy on the left keeps a cloud crossing the loop seam visible.
        for (cloud in layer) {
            for (copy in -1..0) {
                AwanArt(cloud.art, Modifier.offset(y = cloud.y.dp).size(unit * cloud.width, cloud.height.dp)
                    .graphicsLayer {
                        val x = (cloud.x + 390 * (phase?.value ?: 0f)) % 390
                        translationX = unit.toPx() * (x + copy * 390)
                        scaleX = if (cloud.flip) -1f else 1f
                    })
            }
        }
    }
}
