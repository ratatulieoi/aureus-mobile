package com.aureus.moneytracking.ui.dock

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DockSlotsTest {
    private fun layout(width: Float, scale: Float = 1f, rtl: Boolean = false) =
        dockSlots(width, rtl, minTarget = 48f, labelPadding = 8f) { tab, sp ->
            val em = when (tab) {
                DockTab.HOME -> 3.9f
                DockTab.HISTORY -> 3.6f
                DockTab.SUBSCRIPTIONS -> 5.25f
                DockTab.REPORTS -> 3.8f
            }
            em * sp * scale
        }

    @Test fun textFitsBySharingSpaceOrReflowingWithoutLosingTargets() {
        assertEquals(1, layout(228f).rows)
        assertEquals(2, layout(228f, scale = 1.5f).rows)
        for (width in listOf(228f, 268f, 320f, 448f)) {
            for (scale in listOf(1f, 1.5f, 2f)) {
                for (rtl in listOf(true, false)) {
                    val slots = layout(width, scale, rtl)
                    assertEquals(DockTab.entries, (0 until slots.rows).flatMap(slots::tabsIn))
                    DockTab.entries.forEach { tab ->
                        val cell = slots.bounds(tab)
                        assertTrue(cell.width * width >= 47.99f)
                        assertEquals(tab, slots.tabAt(cell.center))
                        assertEquals(cell, slots.lens(tab, null))
                    }
                }
            }
        }
    }

    @Test fun scrubbingBeyondTheRimClampsAndMirrorsEachRow() {
        val slots = layout(228f, scale = 1.5f, rtl = true)
        assertEquals(DockTab.HOME, slots.tabAt(Offset(2f, -.3f)))
        assertEquals(DockTab.HISTORY, slots.tabAt(Offset(-1f, 0f)))
        assertEquals(DockTab.SUBSCRIPTIONS, slots.tabAt(Offset(1f, .8f)))
        assertEquals(DockTab.REPORTS, slots.tabAt(Offset(-1f, 1f)))
        val home = slots.lens(DockTab.HOME, Offset(4f, 0f))
        assertEquals(1f, home.right, 0f)
        assertTrue(home.top < slots.bounds(DockTab.HOME).top)
    }

    @Test fun onlyDeliberateConsumedScrollFoldsAndTheObserverNeverConsumes() {
        val fold = DockFold(48f)
        fun scroll(y: Float, source: NestedScrollSource = NestedScrollSource.UserInput) {
            assertEquals(Offset.Zero, fold.onPostScroll(Offset(0f, y), Offset(0f, -80f), source))
        }
        scroll(-80f, NestedScrollSource.SideEffect)
        scroll(0f)
        scroll(-24f)
        scroll(1f)
        scroll(-24f)
        assertFalse(fold.compact)
        scroll(-24f)
        assertTrue(fold.compact)
        scroll(15f)
        assertTrue(fold.compact)
        scroll(1f)
        assertFalse(fold.compact)
    }
}
