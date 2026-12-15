package com.aureus.moneytracking

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.ComposeTestRule
import org.junit.Assert.assertTrue

/** Scroll with real gestures until the entire row is above the floating dock. */
internal fun ComposeTestRule.touchAboveDock(matcher: SemanticsMatcher) {
    val list = onNode(hasScrollToIndexAction() and !hasAnyAncestor(hasScrollToIndexAction()))
    val row = onNode(matcher)
    repeat(6) {
        waitForIdle()
        val viewport = list.fetchSemanticsNode().boundsInRoot
        val dock = onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.SelectableGroup))
            .fetchSemanticsNode().boundsInRoot
        val node = row.fetchSemanticsNode()
        val bounds = node.boundsInRoot
        val margin = viewport.width * 0.02f
        val bottom = minOf(viewport.bottom, dock.top) - margin
        val top = node.positionInRoot.y
        if (top >= viewport.top - 1 && bounds.bottom <= bottom &&
            bounds.height + 1 >= node.size.height && bounds.width + 1 >= node.size.width) {
            row.assertIsDisplayed().assertIsEnabled().performTouchInput { click() }
            return
        }
        val low = bottom - viewport.top
        val high = low / 2
        assertTrue("No swipe space above dock: $viewport / $dock", high > margin)
        // A restored list position can also leave the target clipped at the top.
        val upwards = top >= viewport.top
        val start = Offset(viewport.width / 2, if (upwards) low else high)
        val end = Offset(viewport.width / 2, if (upwards) high else low)
        list.performTouchInput { swipe(start, end, durationMillis = 600) }
    }
    throw AssertionError("Row did not become fully visible above dock: ${matcher.description}")
}
