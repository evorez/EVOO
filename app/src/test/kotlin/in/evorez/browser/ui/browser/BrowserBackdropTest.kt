package `in`.evorez.browser.ui.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserBackdropTest {
    @Test
    fun thePageIsCapturedOnlyForGlassThatCanUseIt() {
        assertTrue(shouldCaptureBrowserBackdrop(floating = true, glassCanSample = true))
        assertFalse(shouldCaptureBrowserBackdrop(floating = false, glassCanSample = true))
        assertFalse(shouldCaptureBrowserBackdrop(floating = true, glassCanSample = false))
    }

    /** A playing video slows the capture down; it no longer turns the glass opaque. */
    @Test
    fun captureRefreshesSlowerWhileVideoPlays() {
        assertEquals(0L, backdropRecordIntervalMs(videoPlaying = false))
        assertEquals(100L, backdropRecordIntervalMs(videoPlaying = true))
    }
}
