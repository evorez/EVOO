package `in`.evorez.browser.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GesturePolicyTest {

    @Test
    fun collapseDistanceScalesWithDensityAndSensitivity() {
        assertEquals(96f, GesturePolicy.collapseDistancePx(density = 1f, sensitivity = 100), 0.001f)
        assertEquals(192f, GesturePolicy.collapseDistancePx(density = 2f, sensitivity = 100), 0.001f)
        assertEquals(384f, GesturePolicy.collapseDistancePx(density = 2f, sensitivity = 50), 0.001f)
        assertEquals(96f, GesturePolicy.collapseDistancePx(density = 2f, sensitivity = 200), 0.001f)
    }

    @Test
    fun atTopBoundary() {
        assertTrue(GesturePolicy.isAtTop(scrollY = 0, density = 3f))
        assertTrue(GesturePolicy.isAtTop(scrollY = 120, density = 3f)) // exactly 40dp * 3
        assertFalse(GesturePolicy.isAtTop(scrollY = 121, density = 3f))
    }

    @Test
    fun settleBoundary() {
        assertFalse(GesturePolicy.settlesCollapsed(0f))
        assertFalse(GesturePolicy.settlesCollapsed(0.49f))
        assertTrue(GesturePolicy.settlesCollapsed(0.5f))
        assertTrue(GesturePolicy.settlesCollapsed(1f))
    }

    @Test
    fun pullThresholdScales() {
        assertEquals(110f, GesturePolicy.pullThresholdPx(density = 1f, sensitivity = 100), 0.001f)
        assertEquals(440f, GesturePolicy.pullThresholdPx(density = 2f, sensitivity = 50), 0.001f)
        assertEquals(55f, GesturePolicy.pullThresholdPx(density = 1f, sensitivity = 200), 0.001f)
    }
}
