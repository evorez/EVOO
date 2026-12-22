package `in`.evorez.browser.ui.browser

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserBackdropTest {
    @Test
    fun samplesGlassOnlyWhenVisibleAndAvailable() {
        assertTrue(shouldCaptureBrowserBackdrop(floating = true, panelVisible = false, glassCanSample = true, videoPlaying = false))
        assertTrue(shouldCaptureBrowserBackdrop(floating = false, panelVisible = true, glassCanSample = true, videoPlaying = false))
        assertFalse(shouldCaptureBrowserBackdrop(floating = false, panelVisible = false, glassCanSample = true, videoPlaying = false))
        assertFalse(shouldCaptureBrowserBackdrop(floating = true, panelVisible = false, glassCanSample = false, videoPlaying = false))
    }

    @Test
    fun neverSamplesMovingVideoFrames() {
        assertFalse(shouldCaptureBrowserBackdrop(floating = true, panelVisible = false, glassCanSample = true, videoPlaying = true))
        assertFalse(shouldCaptureBrowserBackdrop(floating = false, panelVisible = true, glassCanSample = true, videoPlaying = true))
    }
}
