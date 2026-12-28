package com.aureus.moneytracking.ui.home

import androidx.compose.ui.res.painterResource
import com.aureus.moneytracking.R

import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.aureus.moneytracking.contract.*
import com.aureus.moneytracking.contract.TransactionType.*
import com.aureus.moneytracking.ui.AppActions
import com.aureus.moneytracking.ui.EntryRequest
import com.aureus.moneytracking.ui.design.*

@Composable
internal fun FlowCards(summary: LedgerSummary, hidden: Boolean, pick: (TransactionType) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(start = PageGutter, end = PageGutter, top = 5.dp, bottom = 7.dp)) {
        val gap = ((maxWidth + PageGutter * 2) * .03f).coerceIn(9.dp, 13.dp)
        val inner = ((maxWidth - gap) / 2 - gap * 2.26f).coerceAtLeast(0.dp)
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), Arrangement.spacedBy(gap)) {
            for (type in listOf(INCOME, EXPENSE)) {
                val income = type == INCOME
                val amount = if (income) summary.income else summary.expense
                val price = if (hidden) "••••••" else rupiah(amount)
                val wide = price.length > 12
                val size = if (wide) (inner.value * .113f).coerceIn(12.5f, 16.8f) else (inner.value * .15f).coerceIn(15.75f, 21.75f)
                val shape = RoundedCornerShape(20.dp)
                val tone = flowColors(income)
                val source = remember { MutableInteractionSource() }
                Box(Modifier.weight(1f).fillMaxHeight().pressMotion(source).background(tone.edge, shape).padding(bottom = 3.dp).clip(shape)
                    .background(tone.fill).clickable(source, LocalIndication.current, role = Role.Button, onClickLabel = "Pilih kategori") { pick(type) }) {
                    AwanArt(if (income) "flow-in" else "flow-out", Modifier.align(Alignment.TopEnd).padding(top = 2.dp, end = 10.dp)
                        .size((inner * .26f).coerceIn(32.dp, 39.dp)))
                    Column(Modifier.fillMaxWidth().padding(horizontal = gap * 1.13f).padding(top = 14.dp, bottom = 13.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Text(if (income) "Pemasukan" else "Pengeluaran", Modifier.padding(end = inner * .28f),
                            style = MaterialTheme.typography.labelMedium, color = tone.label,
                            fontWeight = FontWeight.Bold, fontSize = (inner.value * .097f).coerceIn(11.7f, 13.8f).sp, letterSpacing = (-.02).em)
                        key(hidden) {
                            RollingText(price, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold,
                                color = tone.amount,
                                fontSize = size.sp, lineHeight = 1.17.em, letterSpacing = (-.04).em)
                        }
                    }
                }
            }
        }
    }
}

private val tiles = listOf(
    Color(0xFFFFE8B6) to Color(0xFFF4CC7F), Color(0xFFD5ECFF) to Color(0xFFB8D7F2),
    Color(0xFFCFF0DF) to Color(0xFFAADBC6), Color(0xFFFFE1D2) to Color(0xFFF5BBA3),
)

@Composable
internal fun QuickEntries(snapshot: LedgerSnapshot, actions: AppActions, hidden: Boolean, pick: (Boolean) -> Unit, favorites: () -> Unit, history: () -> Unit) {
    val compact = LocalConfiguration.current.screenHeightDp <= 805
    val night = isNight
    val iris = if (night) Mist.link else MaterialTheme.colorScheme.primary
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = if (compact) 7.dp else 10.dp, bottom = if (compact) 13.dp else 18.dp)) {
        val narrow = maxWidth < 365.dp
        val gap = (maxWidth * .03f).coerceIn(9.dp, 13.dp)
        val width = ((maxWidth - PageGutter * 2 - gap * 2) / 3).coerceAtLeast(1.dp)
        val height = minOf(width / 1.34f, if (compact) 73.dp else 96.dp)
        Column {
            Row(Modifier.fillMaxWidth().padding(start = PageGutter, end = PageGutter - 7.dp),
                Arrangement.spacedBy(2.dp), Alignment.CenterVertically) {
                Text("Catat cepat", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge,
                    fontSize = if (narrow) 18.sp else 20.5.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-.043).em)
                val button = Modifier.size(if (narrow) 34.dp else 41.dp, 44.dp)
                MotionIconButton(onClick = { pick(true) }, modifier = button) { Icon(painterResource(R.drawable.glyph_mic), "Catat dengan suara", Modifier.size(20.dp), tint = iris) }
                MotionIconButton(onClick = favorites, modifier = button) { Icon(painterResource(R.drawable.glyph_star), "Kelola favorit", Modifier.size(20.dp), tint = iris) }
                Row(Modifier.motionClick { pick(false) }.heightIn(min = 44.dp).padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("Kategori", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
                        fontSize = if (narrow) 12.sp else 13.sp, color = iris)
                    Icon(painterResource(R.drawable.glyph_right), null, Modifier.size(14.dp), tint = iris)
                }
            }
            val list = rememberLazyListState()
            LazyRow(Modifier.fillMaxWidth().padding(top = 4.dp), state = list, contentPadding = PaddingValues(horizontal = PageGutter),
                horizontalArrangement = Arrangement.spacedBy(gap), flingBehavior = rememberSnapFlingBehavior(list, SnapPosition.Start)) {
                itemsIndexed(snapshot.templates, key = { _, template -> "favorite:${template.id}" }) { index, template ->
                    val (fill, edge) = if (night) {
                        val tone = mistTiles[index % mistTiles.size]
                        tone.night to tone.edge
                    } else tiles[index % tiles.size]
                    val source = remember { MutableInteractionSource() }
                    Column(Modifier.width(width).clickable(source, LocalIndication.current, role = Role.Button,
                        onClick = { actions.entry(EntryRequest.Favorite(template.id)) }),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        RaisedTile(fill, edge, Modifier.fillMaxWidth().height(height).tiltOnPress(source)) {
                            AwanArt(categoryArt(snapshot, template.category, template.type), Modifier.offset(x = -width * .04f).size(width * .65f))
                            Icon(painterResource(R.drawable.glyph_plus), null, Modifier.align(Alignment.BottomEnd).padding(end = 6.dp, bottom = 5.dp)
                                .size(22.dp).background(if (night) Mist.add else Ink, CircleShape).padding(3.dp),
                                tint = if (night) Mist.plus else Color.White)
                        }
                        Text(template.description.ifBlank { template.category }, Modifier.padding(top = 7.dp), maxLines = 1,
                            overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        RollingText(if (hidden) "••••••" else rupiah(template.amount), Modifier.padding(top = 2.dp), textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                item(key = "add") {
                    val source = remember { MutableInteractionSource() }
                    Column(Modifier.width(width).semantics { contentDescription = "Tambah favorit dari riwayat" }
                        .clickable(source, LocalIndication.current, role = Role.Button, onClick = history),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        RaisedTile(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.outlineVariant,
                            Modifier.fillMaxWidth().height(height).tiltOnPress(source)) {
                            Icon(painterResource(R.drawable.glyph_star), null, Modifier.size(36.dp), tint = iris)
                        }
                        Text("Tambah", Modifier.padding(top = 7.dp), color = iris, style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
        }
    }
}

// Observe clickable rather than consuming pointer events that belong to the snapping row.
@Composable
private fun Modifier.tiltOnPress(source: MutableInteractionSource): Modifier {
    if (!motionEnabled()) return this
    var tile by remember { mutableStateOf(IntSize.Zero) }
    var press by remember(source) { mutableStateOf<PressInteraction.Press?>(null) }
    LaunchedEffect(source) {
        source.interactions.collect { event ->
            when (event) {
                is PressInteraction.Press -> press = event
                is PressInteraction.Release -> if (event.press === press) press = null
                is PressInteraction.Cancel -> if (event.press === press) press = null
            }
        }
    }
    val point = press?.pressPosition
    val target = if (point == null || !point.isSpecified || tile.width == 0 || tile.height == 0) Offset.Zero else Offset(
        (2f * point.x / tile.width - 1f).coerceIn(-1f, 1f),
        (2f * point.y / tile.height - 1f).coerceIn(-1f, 1f),
    )
    val tilt = animateOffsetAsState(target, spring(dampingRatio = .76f, stiffness = 640f,
        visibilityThreshold = Offset(.005f, .005f)), label = "Catat cepat")
    return onSizeChanged { tile = it }.graphicsLayer {
        rotationX = -tilt.value.y * 7f
        rotationY = tilt.value.x * 7f
        cameraDistance = 5f
    }
}

@Composable
private fun RaisedTile(fill: Color, edge: Color, modifier: Modifier, content: @Composable BoxScope.() -> Unit) {
    val shape = RoundedCornerShape(21.dp)
    Box(modifier.background(edge, shape).padding(bottom = 3.dp).background(fill, shape),
        contentAlignment = Alignment.Center, content = content)
}
