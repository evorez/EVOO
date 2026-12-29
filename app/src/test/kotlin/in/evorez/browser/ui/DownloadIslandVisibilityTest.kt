package `in`.evorez.browser.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadIslandVisibilityTest {
    @Test fun visibleWhenActiveAndDownloadsNotShowing() {
        assertTrue(downloadIslandVisible(active = true, hiddenByScreen = false))
    }

    @Test fun hiddenWhileDownloadsShowing() {
        assertFalse(downloadIslandVisible(active = true, hiddenByScreen = true))
    }

    @Test fun hiddenWhenInactiveRegardlessOfScreen() {
        assertFalse(downloadIslandVisible(active = false, hiddenByScreen = false))
        assertFalse(downloadIslandVisible(active = false, hiddenByScreen = true))
    }
}
