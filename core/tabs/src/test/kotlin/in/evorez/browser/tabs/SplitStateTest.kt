package `in`.evorez.browser.tabs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SplitStateTest {

    private val split = SplitState(firstTabId = "a", secondTabId = "b")

    @Test
    fun firstPaneIsActiveByDefault() {
        assertEquals(SplitPaneId.FIRST, split.activePane)
        assertEquals("a", split.activeTabId)
        assertEquals("b", split.inactiveTabId)
        assertEquals(SplitPaneId.SECOND, split.inactivePane)
    }

    @Test
    fun panesResolveTheirTabs() {
        assertEquals("a", split.tabId(SplitPaneId.FIRST))
        assertEquals("b", split.tabId(SplitPaneId.SECOND))
        assertEquals(SplitPaneId.SECOND, split.other(SplitPaneId.FIRST))
        assertEquals(SplitPaneId.FIRST, split.other(SplitPaneId.SECOND))
        assertEquals(SplitPaneId.FIRST, split.paneOf("a"))
        assertEquals(SplitPaneId.SECOND, split.paneOf("b"))
        assertNull(split.paneOf("elsewhere"))
        assertTrue(split.contains("b"))
        assertFalse(split.contains("elsewhere"))
    }

    @Test
    fun withTabReplacesOnlyThatPane() {
        assertEquals("z", split.withTab(SplitPaneId.SECOND, "z").secondTabId)
        assertEquals("a", split.withTab(SplitPaneId.SECOND, "z").firstTabId)
    }

    @Test
    fun swappingExchangesTabsAndKeepsTheActiveTabActive() {
        val activeSecond = split.copy(activePane = SplitPaneId.SECOND)
        val swapped = activeSecond.swapped()
        assertEquals("b", swapped.firstTabId)
        assertEquals("a", swapped.secondTabId)
        assertEquals(SplitPaneId.FIRST, swapped.activePane)
        assertEquals("b", swapped.activeTabId)

        val swappedBack = split.swapped()
        assertEquals(SplitPaneId.SECOND, swappedBack.activePane)
        assertEquals("a", swappedBack.activeTabId)
    }

    @Test
    fun ratioIsClampedToTheSplitBounds() {
        assertEquals(SplitPolicy.MIN_RATIO, SplitPolicy.clampRatio(0.05f), 0.0001f)
        assertEquals(SplitPolicy.MAX_RATIO, SplitPolicy.clampRatio(0.95f), 0.0001f)
        assertEquals(0.5f, SplitPolicy.clampRatio(0.5f), 0.0001f)
        assertEquals(0.53f, SplitPolicy.snapped(0.534f), 0.0001f)
        assertEquals(SplitPolicy.MIN_RATIO, SplitPolicy.snapped(0.1f), 0.0001f)
    }

    @Test
    fun draggingMovesTheRatioAndStopsAtTheEdges() {
        assertEquals(0.6f, SplitPolicy.draggedRatio(0.5f, 200f, 2_000f), 0.0001f)
        assertEquals(0.4f, SplitPolicy.draggedRatio(0.5f, -200f, 2_000f), 0.0001f)
        assertEquals(SplitPolicy.MAX_RATIO, SplitPolicy.draggedRatio(0.7f, 5_000f, 2_000f), 0.0001f)
        assertEquals(SplitPolicy.MIN_RATIO, SplitPolicy.draggedRatio(0.3f, -5_000f, 2_000f), 0.0001f)
    }

    @Test
    fun draggingWithNoContainerOrNonFiniteDragKeepsTheRatio() {
        assertEquals(0.5f, SplitPolicy.draggedRatio(0.5f, 100f, 0f), 0.0001f)
        assertEquals(0.5f, SplitPolicy.draggedRatio(0.5f, Float.NaN, 2_000f), 0.0001f)
        assertEquals(0.5f, SplitPolicy.draggedRatio(0.5f, Float.POSITIVE_INFINITY, 2_000f), 0.0001f)
    }

    @Test
    fun tabsStateCarriesTheSplit() {
        val state = TabsState(split = split)
        assertEquals(split, state.split)
        assertNull(TabsState().split)
    }
    // FIX-05: both panes are on screen together, so both must be treated
    // as visible (session resumed) regardless of which has focus.
    @Test
    fun visibleTabIdsCoverBothPanesUntilMaximized() {
        assertEquals(setOf("a", "b"), split.visibleTabIds("a"))
        assertEquals(setOf("a", "b"), split.visibleTabIds(null))
        val maxed = split.copy(maximizedPane = SplitPaneId.SECOND)
        assertEquals(setOf("b"), maxed.visibleTabIds("b"))
        // The selection mirror is always honoured.
        assertEquals(setOf("a", "b"), maxed.visibleTabIds("a"))
    }

    @Test
    fun sessionVisibilityRunsVisibleOrPlayingOnly() {
        val visible = setOf("a", "b")
        assertTrue(SessionVisibility.shouldRun("a", visible, mediaPlaying = false))
        assertTrue(SessionVisibility.shouldRun("b", visible, mediaPlaying = false))
        assertFalse(SessionVisibility.shouldRun("c", visible, mediaPlaying = false))
        assertTrue(SessionVisibility.shouldRun("c", visible, mediaPlaying = true))
    }

}
