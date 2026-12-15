package com.aureus.moneytracking.ui.dock

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import kotlin.math.abs

/** Fractions of the inside of the rim, shared by measurement, drag hit testing and the lens. */
internal class DockSlots(
    val rows: Int,
    val fontSize: Int,
    private val boxes: List<Rect>,
) {
    private val columns = DockTab.entries.size / rows

    fun tabsIn(row: Int) = DockTab.entries.subList(row * columns, (row + 1) * columns)

    fun bounds(tab: DockTab) = boxes[tab.ordinal]

    fun tabAt(point: Offset): DockTab {
        val hit = Offset(point.x.coerceIn(0f, .99999f), point.y.coerceIn(0f, .99999f))
        return DockTab.entries.firstOrNull { hit in bounds(it) } ?: DockTab.HOME
    }

    fun lens(tab: DockTab, drag: Offset?): Rect {
        val cell = bounds(tab)
        if (drag == null) return cell
        val shift = (drag.x - cell.center.x).coerceIn(-cell.width * .5f, cell.width * .5f)
        return Rect(
            left = (cell.left + shift * .45f - .01f).coerceAtLeast(0f),
            top = cell.top - cell.height * .05f,
            right = (cell.right + shift * .45f + .01f).coerceAtMost(1f),
            bottom = cell.bottom - cell.height * .03f,
        )
    }
}

/** Reserve actual label widths before distributing spare space. At large type use two full rows. */
internal fun dockSlots(
    width: Float,
    rtl: Boolean,
    minTarget: Float,
    labelPadding: Float,
    measure: (DockTab, Int) -> Float,
): DockSlots {
    for (columns in listOf(4, 2)) {
        for (fontSize in 12 downTo 11) {
            val groups = DockTab.entries.map { tab ->
                (measure(tab, fontSize) + labelPadding).coerceAtLeast(minTarget)
            }.chunked(columns)
            if ((columns > 2 || fontSize > 11) && groups.any { it.sum() > width }) continue
            val ratios = listOf(1f, .95f, 1.24f, 1f)
            val preferred = ratios.map { width * it / ratios.sum() }
            val exact = columns == 4 && groups.first().indices.all { preferred[it] >= groups.first()[it] }
            val boxes = buildList {
                groups.forEachIndexed { row, widths ->
                    val total = widths.sum()
                    val spare = (width - total).coerceAtLeast(0f) / columns
                    val rowHeight = 1f / groups.size
                    var start = 0f
                    widths.forEachIndexed { column, minimum ->
                        val cell = if (exact) preferred[column] else minimum + spare
                        val end = if (column == columns - 1) 1f else start + cell / maxOf(total, width)
                        add(Rect(
                            if (rtl) 1f - end else start, row * rowHeight,
                            if (rtl) 1f - start else end, (row + 1) * rowHeight,
                        ))
                        start = end
                    }
                }
            }
            return DockSlots(groups.size, fontSize, boxes)
        }
    }
    error("Missing dock layout")
}

internal class DockFold(private val threshold: Float) : NestedScrollConnection {
    var compact by mutableStateOf(false)
        private set
    private var travel = 0f

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (source == NestedScrollSource.UserInput && abs(consumed.y) > abs(consumed.x)) {
            val delta = consumed.y
            travel = if (delta * travel < 0f) delta else travel + delta
            if (travel <= -threshold) compact = true
            if (travel >= threshold / 3f) compact = false
        }
        return Offset.Zero
    }

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
        travel = 0f
        return Velocity.Zero
    }
}
