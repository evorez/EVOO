package `in`.evorez.browser.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolbarPlacementTest {
    private val toolbar = ToolbarSettings()

    private fun drop(x: Float, y: Float) = ToolbarPlacement.drop(toolbar, x, y, width = 1000f, height = 2000f, snap = 120f)

    @Test
    fun staysWhereItIsDropped() {
        val moved = drop(250f, 900f)
        assertTrue(moved.isFree)
        assertEquals(250 to 450, moved.freeX to moved.freeY)
    }

    @Test
    fun docksNearTheTopAndBottom() {
        assertEquals(PillPosition.TOP, drop(400f, 90f).position)
        assertEquals(PillPosition.BOTTOM, drop(400f, 1900f).position)
        assertEquals(PillPosition.FREE, drop(400f, 1700f).position)
    }

    @Test
    fun keepsItsPlaceWhenTheScreenTurns() {
        val moved = drop(500f, 1000f)
        // Centred before the turn, centred after it.
        assertEquals(850, ToolbarPlacement.edge(moved.freeX, size = 300, available = 2000))
    }

    @Test
    fun neverLeavesTheScreen() {
        assertEquals(0, ToolbarPlacement.edge(0, size = 300, available = 1000))
        assertEquals(700, ToolbarPlacement.edge(1000, size = 300, available = 1000))
        assertEquals(0, ToolbarPlacement.edge(500, size = 1400, available = 1000))
    }

    @Test
    fun ignoresADropBeforeLayout() {
        assertEquals(toolbar, ToolbarPlacement.drop(toolbar, 5f, 5f, width = 0f, height = 0f, snap = 10f))
    }

    @Test
    fun onlyPillsMove() {
        assertFalse(ToolbarSettings(style = ToolbarStyle.BAR, position = PillPosition.FREE).isFree)
        assertFalse(ToolbarSettings(style = ToolbarStyle.SPLIT, position = PillPosition.FREE).isFree)
        assertTrue(ToolbarSettings(style = ToolbarStyle.EXPANDED, position = PillPosition.FREE).isFree)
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
