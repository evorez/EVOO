package `in`.evorez.browser

import androidx.compose.ui.test.click
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import `in`.evorez.browser.ui.browser.FULLSCREEN_PILL_TAG
import `in`.evorez.browser.ui.browser.FULLSCREEN_TAP_TAG
import `in`.evorez.browser.ui.browser.TOOLBAR_TAG
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Fullscreen mode collapses only EVO's own bars: scrolling down tucks the toolbar into
 * the little pill, scrolling up never brings it back, and only tapping the pill does.
 */
@RunWith(AndroidJUnit4::class)
@LargeTest
class FullscreenModeTest : BrowserTest() {
    @Test
    fun fullscreenModeCollapsesOnScrollDownAndOnlyThePillExpandsIt() {
        load("/article", "The quiet science of tides")
        try {
            ui { container.updateSettings { it.copy(isFullscreenMode = true) } }
            compose.waitForIdle()
            // The toolbar starts out whole, on the page as on any other.
            waitFor("the toolbar whole at first") { vm.toolbarCollapse < 0.5f }
            waitFor("the toolbar on screen") {
                compose.onAllNodesWithTag(TOOLBAR_TAG).fetchSemanticsNodes().isNotEmpty()
            }

            // Scrolling down collapses it into the little pill, and scrolling back up
            // does not bring it back.
            scrollPage(down = true)
            waitFor("scrolling down to collapse the toolbar") { vm.toolbarCollapse >= 0.5f }
            waitFor("the collapsed pill to appear") {
                compose.onAllNodesWithTag(FULLSCREEN_PILL_TAG).fetchSemanticsNodes().isNotEmpty()
            }
            screenshot("39-fullscreen-pill")
            scrollPage(down = false)
            compose.waitForIdle()
            Thread.sleep(900)
            assertTrue("scrolling up must not un-collapse the toolbar", vm.toolbarCollapse >= 0.5f)

            // Tapping the pill brings the toolbar back, spring and all.
            tapPill()
            waitFor("the pill tap to expand the toolbar") { vm.toolbarCollapse < 0.5f }
            waitFor("the toolbar back on screen") {
                compose.onAllNodesWithTag(TOOLBAR_TAG).fetchSemanticsNodes().isNotEmpty()
            }
            screenshot("40-fullscreen-expanded")

            // A tap on the page itself tucks it away again.
            tapPage()
            waitFor("a page tap to collapse the toolbar") { vm.toolbarCollapse >= 0.5f }

            // Back is just Back here: with a second page loaded, it walks the history.
            tapPill()
            waitFor("the pill tap to expand the toolbar again") { vm.toolbarCollapse < 0.5f }
            load("/second", "Second page")
            compose.waitForIdle()
            back()
            waitForTitle("The quiet science of tides")
        } finally {
            ui { container.updateSettings { it.copy(isFullscreenMode = false) } }
        }
    }

    /** A real tap at the centre of the page. */
    private fun tapPage() {
        compose.onNodeWithTag(FULLSCREEN_TAP_TAG).performTouchInput { click(center) }
        compose.waitForIdle()
    }

    /** A real tap on the collapsed toolbar pill. */
    private fun tapPill() {
        compose.onNodeWithTag(FULLSCREEN_PILL_TAG).performTouchInput { click(center) }
        compose.waitForIdle()
    }

    /** Swipes the page: finger up scrolls down the page, finger down scrolls back up. */
    private fun scrollPage(down: Boolean) {
        val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        val upper = device.displayHeight / 3
        val lower = device.displayHeight * 2 / 3
        if (down) {
            device.swipe(device.displayWidth / 2, lower, device.displayWidth / 2, upper, 30)
        } else {
            device.swipe(device.displayWidth / 2, upper, device.displayWidth / 2, lower, 30)
        }
        compose.waitForIdle()
    }
}
