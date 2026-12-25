package `in`.evorez.browser

import androidx.compose.ui.test.click
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import `in`.evorez.browser.ui.browser.FULLSCREEN_TAP_TAG
import `in`.evorez.browser.ui.browser.TOOLBAR_TAG
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** True fullscreen mode: the bars stay hidden until the page is tapped. */
@RunWith(AndroidJUnit4::class)
@LargeTest
class FullscreenModeTest : BrowserTest() {
    @Test
    fun fullscreenModeHidesBarsUntilTapAndBackHidesThemFirst() {
        load("/article", "The quiet science of tides")
        try {
            ui { container.updateSettings { it.copy(isFullscreenMode = true) } }
            compose.waitForIdle()
            waitFor("the toolbar to tuck away") { vm.toolbarCollapse >= 0.5f }
            waitFor("the toolbar to leave the screen") {
                compose.onAllNodesWithTag(TOOLBAR_TAG).fetchSemanticsNodes().isEmpty()
            }
            screenshot("39-fullscreen-hidden")

            // Scrolling must not bring the bars back.
            val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
            device.swipe(
                device.displayWidth / 2, device.displayHeight * 2 / 3,
                device.displayWidth / 2, device.displayHeight / 3, 30,
            )
            compose.waitForIdle()
            Thread.sleep(800)
            assertTrue("scrolling must not show the bars", vm.toolbarCollapse >= 0.5f)

            // A tap on the page shows them, another tap hides them again.
            tapPage()
            waitFor("a tap to show the bars") { vm.toolbarCollapse < 0.5f }
            waitFor("the toolbar back on screen") {
                compose.onAllNodesWithTag(TOOLBAR_TAG).fetchSemanticsNodes().isNotEmpty()
            }
            screenshot("40-fullscreen-shown")
            tapPage()
            waitFor("a tap to hide the bars") { vm.toolbarCollapse >= 0.5f }

            // Navigating to another page keeps them hidden.
            load("/second", "Second page")
            compose.waitForIdle()
            assertTrue("bars stay hidden after navigating", vm.toolbarCollapse >= 0.5f)

            // With the bars showing, Back first tucks them away instead of going back.
            tapPage()
            waitFor("a tap to show the bars again") { vm.toolbarCollapse < 0.5f }
            back()
            waitFor("back to tuck the bars away") { vm.toolbarCollapse >= 0.5f }
            assertEquals("Second page", pageTitle())

            // The next Back walks the page history as usual.
            tapPage()
            waitFor("a tap to show the bars once more") { vm.toolbarCollapse < 0.5f }
            back()
            waitForTitle("The quiet science of tides")
            screenshot("41-fullscreen-back-to-article")
        } finally {
            ui { container.updateSettings { it.copy(isFullscreenMode = false) } }
        }
    }

    /** A real tap at the centre of the page. */
    private fun tapPage() {
        compose.onNodeWithTag(FULLSCREEN_TAP_TAG).performTouchInput { click(center) }
        compose.waitForIdle()
    }
}
