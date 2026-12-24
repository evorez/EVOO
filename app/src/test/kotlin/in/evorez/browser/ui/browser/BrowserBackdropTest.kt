package `in`.evorez.browser.ui.browser

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserBackdropTest {
    @Test
    fun thePageIsCapturedOnlyForGlassThatCanUseIt() {
        assertTrue(shouldCaptureBrowserBackdrop(floating = true, glassCanSample = true, videoPlaying = false))
        assertFalse(shouldCaptureBrowserBackdrop(floating = false, glassCanSample = true, videoPlaying = false))
        assertFalse(shouldCaptureBrowserBackdrop(floating = true, glassCanSample = false, videoPlaying = false))
    }

    @Test
    fun playingVideoIsNeverCaptured() {
        assertFalse(shouldCaptureBrowserBackdrop(floating = true, glassCanSample = true, videoPlaying = true))
    }
}
