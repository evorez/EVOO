package `in`.evorez.browser.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AddressBarPlacementTest {
    private val addressBar = AddressBarSettings()

    private fun drop(x: Float, y: Float) = AddressBarPlacement.drop(addressBar, x, y, width = 1000f, height = 2000f, snap = 120f)

    @Test
    fun droppedMidScreenDocksToTheNearerEdge() {
        // EVO-09: free positioning is gone — a drop anywhere settles top or
        // bottom, never floating where it fell.
        assertEquals(PillPosition.TOP, drop(250f, 900f).position)
        assertEquals(PillPosition.BOTTOM, drop(250f, 1500f).position)
        assertFalse(drop(250f, 900f).isFree)
    }

    @Test
    fun docksNearTheTopAndBottom() {
        assertEquals(PillPosition.TOP, drop(400f, 90f).position)
        assertEquals(PillPosition.BOTTOM, drop(400f, 1900f).position)
        assertEquals(PillPosition.BOTTOM, drop(400f, 1700f).position)
    }

    @Test
    fun edgeCentresWithinTheAvailableSpace() {
        // Centred before the turn, centred after it.
        assertEquals(850, AddressBarPlacement.edge(500, size = 300, available = 2000))
    }

    @Test
    fun neverLeavesTheScreen() {
        assertEquals(0, AddressBarPlacement.edge(0, size = 300, available = 1000))
        assertEquals(700, AddressBarPlacement.edge(1000, size = 300, available = 1000))
        assertEquals(0, AddressBarPlacement.edge(500, size = 1400, available = 1000))
    }

    @Test
    fun ignoresADropBeforeLayout() {
        assertEquals(addressBar, AddressBarPlacement.drop(addressBar, 5f, 5f, width = 0f, height = 0f, snap = 10f))
    }

    private fun dockTabBar(left: Float, top: Float, right: Float, bottom: Float) =
        AddressBarPlacement.dropTabBar(TabBarSettings(enabled = true), left, top, right, bottom, width = 1000f, height = 2000f).position

    @Test
    fun theTabBarDocksToTheEdgeItLandsNearest() {
        assertEquals(TabBarPosition.TOP, dockTabBar(400f, 0f, 600f, 60f))
        assertEquals(TabBarPosition.BOTTOM, dockTabBar(400f, 1940f, 600f, 2000f))
        assertEquals(TabBarPosition.LEFT, dockTabBar(0f, 900f, 80f, 1100f))
        assertEquals(TabBarPosition.RIGHT, dockTabBar(920f, 900f, 1000f, 1100f))
    }

    @Test
    fun aWideTabBarPulledSidewaysStillReachesTheSide() {
        // Its centre stays near the middle horizontally, but its rim is at the left edge.
        assertEquals(TabBarPosition.LEFT, dockTabBar(0f, 900f, 940f, 960f))
        // Dropped along the bottom, the bottom edge wins over the closer sides.
        assertEquals(TabBarPosition.BOTTOM, dockTabBar(30f, 1920f, 970f, 1980f))
    }

    @Test
    fun theTabBarAlwaysDocksAndKeepsItsOtherSettings() {
        val bar = TabBarSettings(enabled = true, height = 60)
        for (position in TabBarPosition.entries) {
            val dropped = AddressBarPlacement.dropTabBar(bar.copy(position = position), 450f, 950f, 550f, 1050f, width = 1000f, height = 2000f)
            assertTrue(dropped.position in TabBarPosition.entries)
            assertEquals(true to 60, dropped.enabled to dropped.height)
        }
    }

    @Test
    fun theTabBarHeightIsKeptInRange() {
        assertEquals(72, TabBarSettings(height = 999).sanitized().height)
        assertEquals(46, TabBarSettings(height = 1).sanitized().height)
    }

    @Test
    fun ignoresATabBarDropBeforeLayout() {
        val bar = TabBarSettings(enabled = true)
        assertEquals(bar, AddressBarPlacement.dropTabBar(bar, 1f, 1f, 2f, 2f, width = 0f, height = 0f))
    }

    @Test
    fun freePositionIsRetiredForEveryStyle() {
        // EVO-09: even a saved FREE value no longer rests free anywhere.
        assertFalse(AddressBarSettings(style = AddressBarStyle.BAR, position = PillPosition.FREE).isFree)
        assertFalse(AddressBarSettings(style = AddressBarStyle.SPLIT, position = PillPosition.FREE).isFree)
        assertFalse(AddressBarSettings(style = AddressBarStyle.EXPANDED, position = PillPosition.FREE).isFree)
    }

    private fun mode(id: Int, hertz: Float, width: Int = 1080) = DisplayMode(id, width, 2400, hertz)

    @Test
    fun picksTheFastestModeWithoutChangingResolution() {
        val modes = listOf(mode(1, 60f), mode(2, 90f), mode(3, 119.88f), mode(4, 144f, width = 720))
        val now = modes.first()
        assertEquals(3, DisplayModes.pick(modes, now, RefreshRate.HIGHEST)?.id)
        assertEquals(3, DisplayModes.pick(modes, now, RefreshRate.HZ_120)?.id)
        assertEquals(2, DisplayModes.pick(modes, now, RefreshRate.HZ_90)?.id)
        assertEquals(1, DisplayModes.pick(modes, now, RefreshRate.HZ_60)?.id)
        // EVO2-09: the settings UI may only offer rates the display reports.
        assertEquals(listOf(144, 119, 90, 60), DisplayModes.supported(modes))
        assertNull(DisplayModes.pick(modes, now, RefreshRate.SYSTEM))
    }

    @Test
    fun fallsBackToWhatTheDisplayHas() {
        val modes = listOf(mode(1, 60f))
        assertEquals(1, DisplayModes.pick(modes, modes.first(), RefreshRate.HZ_120)?.id)
        val fast = listOf(mode(7, 120f))
        assertEquals(7, DisplayModes.pick(fast, fast.first(), RefreshRate.HZ_60)?.id)
    }
}
