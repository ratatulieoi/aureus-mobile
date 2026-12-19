package com.aureus.moneytracking.ui.subscriptions

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.DragHandle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.aureus.moneytracking.contract.Subscription
import com.aureus.moneytracking.ui.design.AureusSheet
import com.aureus.moneytracking.ui.design.MotionIconButton
import com.aureus.moneytracking.ui.design.PrimaryButton
import com.aureus.moneytracking.ui.design.pressMotion
import kotlin.math.roundToInt
import java.time.LocalDate
import kotlinx.coroutines.launch

@Composable
internal fun SubscriptionOrder(
    items: List<Subscription>, today: LocalDate, busy: Boolean, close: () -> Unit, save: (List<String>, Boolean) -> Unit,
) {
    val lookup = remember(items) { items.associateBy { it.id } }
    var order by rememberSaveable(items) { mutableStateOf(ArrayList(lookup.keys)) }
    if (order.size != lookup.size || order.toSet() != lookup.keys) {
        LaunchedEffect(Unit) { close() }
        return
    }
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val height = 68.dp
    val rowPx = with(LocalDensity.current) { height.roundToPx() }
    var source by remember { mutableIntStateOf(-1) }
    var center by remember { mutableFloatStateOf(0f) }
    var announcement by remember { mutableStateOf("") }
    fun target() = ((center + scroll.value) / rowPx - .5f).roundToInt().coerceIn(order.indices)
    val highlighted by remember(rowPx, scroll, items) {
        derivedStateOf { if (source < 0) -1 else target() }
    }
    fun move(from: Int, to: Int) {
        if (from == to || busy) return
        val id = order[from]
        order = ArrayList(order).apply { add(to, removeAt(from)) }
        announcement = "${lookup.getValue(id).name}, posisi ${to + 1} dari ${order.size}"
        scope.launch {
            val top = to * rowPx
            val bottom = top + rowPx
            if (top < scroll.value) scroll.scrollTo(top)
            else if (bottom > scroll.value + scroll.viewportSize) scroll.scrollTo(bottom - scroll.viewportSize)
        }
    }
    LaunchedEffect(source) {
        if (source < 0) return@LaunchedEffect
        while (true) {
            withFrameNanos { }
            val edge = minOf(rowPx * .7f, scroll.viewportSize / 3f)
            val delta = center - center.coerceIn(edge, scroll.viewportSize - edge)
            if (delta != 0f) scroll.scrollBy(delta.coerceIn(-edge, edge) * .2f)
        }
    }
    val enabled = !busy && source < 0
    AureusSheet("Urutkan tagihan", onDismiss = { if (enabled) close() }, guardDismissal = !enabled, footer = {
        PrimaryButton("Simpan urutan", { save(order.toList(), true) }, enabled = enabled)
    }) {
        Column(Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(scroll)) {
            order.forEachIndexed { index, id ->
                key(id) {
                    val item = lookup.getValue(id)
                    val decoration = when {
                        source == index -> Modifier.zIndex(1f).graphicsLayer {
                            translationY = center + scroll.value - (index + .5f) * rowPx
                        }.background(MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.shapes.medium)
                        highlighted == index -> Modifier.border(2.dp, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.medium)
                        else -> Modifier
                    }
                    Row(Modifier.fillMaxWidth().height(height).then(decoration), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.DragHandle, null, Modifier.size(44.dp).pointerInput(index, busy) {
                            if (busy) return@pointerInput
                            try {
                                detectDragGestures(
                                    onDragStart = { center = (index + .5f) * rowPx - scroll.value; source = index },
                                    onDrag = { change, delta -> change.consume(); center += delta.y },
                                    onDragCancel = { source = -1 },
                                    onDragEnd = { source = -1; move(index, target()) },
                                )
                            } finally {
                                if (source == index) source = -1
                            }
                        }.padding(10.dp))
                        ServiceBadge(item.name, item.icon, 36.dp, item.tone())
                        Column(Modifier.weight(1f).padding(horizontal = 6.dp).semantics(mergeDescendants = true) {
                            stateDescription = "Posisi ${index + 1} dari ${order.size}"
                        }) {
                            Text(item.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (item.paused) Note("Dijeda") else if (item.expired(today)) Note("Berakhir")
                        }
                        MotionIconButton(tapSound = true, onClick = { move(index, index - 1) }, enabled = enabled && index > 0) {
                            Icon(Icons.Outlined.ArrowUpward, "Naikkan ${item.name}")
                        }
                        MotionIconButton(tapSound = true, onClick = { move(index, index + 1) }, enabled = enabled && index < order.lastIndex) {
                            Icon(Icons.Outlined.ArrowDownward, "Turunkan ${item.name}")
                        }
                    }
                }
            }
        }
        if (announcement.isNotEmpty()) Note(announcement, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        val sort = remember { MutableInteractionSource() }
        OutlinedButton(onClick = { save(items.sortedWith(byDueDate).map { it.id }, false) },
            enabled = enabled, interactionSource = sort, modifier = Modifier.fillMaxWidth().pressMotion(sort, enabled)) { Text("Urutkan berdasarkan jatuh tempo") }
    }
}
