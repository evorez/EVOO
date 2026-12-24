package `in`.evorez.browser

import android.graphics.Color
import android.os.Build
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import `in`.evorez.browser.model.GlassSettings
import `in`.evorez.browser.model.ToolbarStyle
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The glass toolbar floating over web pages, and the gestures on it. */
@RunWith(AndroidJUnit4::class)
@LargeTest
class ToolbarTest : BrowserTest() {
    @Test
    fun glassPillBlursTheScrollingPageBehindIt() {
        assumeTrue("Blur needs Android 12", Build.VERSION.SDK_INT >= 31)
        load("/stripes", "Stripes")
        waitFor("the page to reach under the pill") { pageBottom() >= pillBounds().second }
        waitFor("the stripes to be drawn") { pageIsDrawn() }
        screenshot("22-glass-over-page")

        // A row inside the address, past its bent rim, and one in the page above the toolbar.
        val (top, bottom) = pillBounds()
        val inset = (14 * activity.resources.displayMetrics.density).roundToInt()
        val bitmap = checkNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
        // Beside the site's name, which stands in the middle.
        val piece = address().fetchSemanticsNode().boundsInWindow
        val columns = piece.left.roundToInt()..(piece.left + piece.width * 0.22f).roundToInt()
        fun reds(y: Int) = columns.map { Color.red(bitmap.getPixel(it, y)) }
        val above = reds(top - 80)
        val inside = reds(top + inset)
        assertTrue("Stripes should be sharp above the pill: ${above.min()}..${above.max()}", above.max() - above.min() > 180)
        assertTrue("The pill should blur them: ${inside.min()}..${inside.max()} at $top..$bottom", inside.max() - inside.min() < 60)
        val pixel = bitmap.getPixel(columns.last, top + inset)
        assertTrue(
            "The blurred page should show through: ${Integer.toHexString(pixel)}",
            Color.red(pixel) > Color.green(pixel) + 20 && Color.blue(pixel) > Color.green(pixel) + 20,
        )
    }

    /** The glass draws the page a second time to blur it, which must never blank the page itself. */
    @Test
    fun thePageStaysDrawnBehindTheGlass() {
        load("/article", "The quiet science of tides")
        waitFor("the page to be drawn") { pageIsDrawn() }
        val still = blankCaptures()
        val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        device.swipe(device.displayWidth / 2, device.displayHeight * 2 / 3, device.displayWidth / 2, device.displayHeight / 2, 40)
        val scrolled = blankCaptures()
        screenshot("33-article-scrolled")
        InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")?.let {
            File(it, "device-info-blank-api${Build.VERSION.SDK_INT}.txt")
                .writeText("Blank page captures: $still still, $scrolled after scrolling, of $CAPTURES each\n")
        }
        assertEquals("Blank captures of a still page and after scrolling", 0 to 0, still to scrolled)
    }

    /** How many of [CAPTURES] screenshots, each after the page has changed a little, show no page. */
    private fun blankCaptures(): Int = (1..CAPTURES).count { step ->
        evaluate("document.body.style.color = 'rgb(0,0,$step)'")
        compose.waitForIdle()
        Thread.sleep(80)
        !pageIsDrawn()
    }

    /** Whether the middle of the screen has any dark text on it. */
    private fun pageIsDrawn(): Boolean {
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot() ?: return false
        val rows = bitmap.height * 3 / 10..bitmap.height * 6 / 10 step 3
        return rows.any { y -> (bitmap.width / 10..bitmap.width * 9 / 10 step 3).any { x -> Color.red(bitmap.getPixel(x, y)) < 90 } }
    }

    /** Nothing may be drawn behind the toolbar, so the page's own bar moves instead. */
    @Test
    fun barsOfThePageAreRaisedAboveTheToolbar() {
        load("/fixedbar", "Fixed bar")
        waitFor("the page to reach under the toolbar") { pageBottom() >= pillBounds().second }
        waitFor("the page's bar to be raised") { cssBottom("bar") <= toolbarTopInPage() }
        screenshot("23-raised-page-bar")
        // Scrolled to its end, the page clears the toolbar too.
        evaluate("window.scrollTo(0, document.documentElement.scrollHeight)")
        waitFor("the end of the page to clear the toolbar") { cssBottom("end") <= toolbarTopInPage() + 1 }
    }

    /** A page exactly as tall as the screen can't be scrolled, so it has to end above the toolbar. */
    @Test
    fun pagesThatFillTheScreenEndAboveTheToolbarInTheirOwnColour() {
        load("/chat", "Chat")
        waitFor("the page to end above the toolbar") { pageBottom() <= pillBounds().first }
        waitFor("the page's colours") { vm.session.value?.state?.value?.bottomColor == PAGE_COLOR }
        screenshot("25-full-height-page")
        val bitmap = checkNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
        // Between the page and the edge of the screen, beside the toolbar.
        assertColor("below the page", PAGE_COLOR, bitmap.getPixel(4, (pillBounds().first + pillBounds().second) / 2))
        assertColor("behind the status bar", PAGE_COLOR, bitmap.getPixel(4, 4))
    }

    private fun assertColor(where: String, expected: Int, actual: Int) {
        val apart = listOf(Color.red(expected) - Color.red(actual), Color.green(expected) - Color.green(actual), Color.blue(expected) - Color.blue(actual))
        assertTrue("$where: ${Integer.toHexString(actual)} instead of ${Integer.toHexString(expected)}", apart.all { abs(it) <= 12 })
    }

    /** Bottom of the element [id] in CSS pixels. */
    private fun cssBottom(id: String) = evaluate("document.getElementById('$id').getBoundingClientRect().bottom").toDouble()

    /** Where the toolbar starts, in the page's CSS pixels. */
    private fun toolbarTopInPage() = (pillBounds().first - pageTop()) / activity.resources.displayMetrics.density.toDouble()

    @Test
    fun swipingTheToolbarSwitchesTabsAndOpensTheOverview() {
        load("/home", "EVO test home")
        openNewTab()
        load("/second", "Second page")

        swipeAddress(x = 0.45f, y = 0f)
        waitForTitle("EVO test home")
        swipeAddress(x = -0.45f, y = 0f)
        waitForTitle("Second page")

        swipeAddress(x = 0f, y = -5f)
        waitForText("Done")
        waitForText("EVO test home")
        screenshot("24-overview-from-swipe")
    }

    @Test
    fun scrollingDownTucksTheToolbarAwayAndScrollingUpBringsItBack() {
        load("/stripes", "Stripes")
        waitFor("the page to reach under the pill") { pageBottom() >= pillBounds().second }
        // Let the page draw before touching it.
        Thread.sleep(1_500)
        val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        val x = device.displayWidth / 2
        val high = device.displayHeight / 3
        val low = device.displayHeight * 2 / 3
        // Swipe again only if the page itself never moved, as when the emulator drops the touch.
        // A page that scrolls under a toolbar that stays put is a failure.
        var scrolled = 0.0
        var swipes = 0
        while (scrolled == 0.0 && swipes < 4) {
            device.swipe(x, low, x, high, 40)
            swipes++
            Thread.sleep(1_000)
            scrolled = evaluate("window.scrollY").toDouble()
        }
        InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")?.let {
            File(it, "device-info-scroll-api${Build.VERSION.SDK_INT}.txt").writeText("Toolbar scroll test: $swipes swipe(s), page moved $scrolled px\n")
        }
        assertTrue("The page never scrolled", scrolled > 0)
        waitFor("the toolbar to tuck away after the page moved $scrolled px") { menuIsGone() }
        screenshot("27-reading")
        device.swipe(x, high, x, low, 40)
        waitFor("the toolbar to come back") {
            compose.onAllNodesWithContentDescription("Share").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun theToolbarStaysWholeWhenMinimisingIsOff() {
        try {
            ui { container.updateSettings { it.copy(minimizeToolbar = false) } }
            waitFor("minimising to be off") { !container.settings.minimizeToolbar }
            load("/stripes", "Stripes")
            swipeAddress(x = 0f, y = 1f)
            evaluate("window.scrollTo(0, 1200)")
            Thread.sleep(800)
            compose.waitForIdle()
            assertFalse("The toolbar shrank", menuIsGone())
        } finally {
            ui { container.updateSettings { it.copy(minimizeToolbar = true) } }
        }
    }

    @Test
    fun theSmallToolbarOpensAgainWhenTapped() {
        load("/article", "The quiet science of tides")
        swipeAddress(x = 0f, y = 1f)
        waitFor("the toolbar to shrink") { menuIsGone() }
        compose.onNodeWithContentDescription("Address:", substring = true).assertExists()
        screenshot("28-small-toolbar")
        compose.onNodeWithContentDescription("Show toolbar").performClick()
        waitFor("the toolbar to come back") { !menuIsGone() }
    }

    /** The restored pre-island styles: a floating pill, a docked bar and the expanded pill. */
    @Test
    fun everyOldStyleKeepsTheAddressAndMenu() {
        load("/article", "The quiet science of tides")
        try {
            for (style in listOf(ToolbarStyle.FLOATING, ToolbarStyle.DOCK, ToolbarStyle.EXPANDED)) {
                ui { container.updateSettings { it.copy(toolbarStyle = style) } }
                waitFor("the $style toolbar") { container.settings.toolbarStyle == style }
                compose.waitForIdle()
                compose.onNodeWithContentDescription("Address:", substring = true).assertExists()
                compose.onNodeWithContentDescription("Menu").assertExists()
                compose.onNodeWithContentDescription("Tabs:", substring = true).assertExists()
                screenshot("34-old-toolbar-$style")
            }
        } finally {
            ui { container.updateSettings { it.copy(toolbarStyle = ToolbarStyle.ISLAND) } }
        }
    }

    /** The old pill morphs down to just the site name while reading, and tap brings it back. */
    @Test
    fun theFloatingOldToolbarShrinksToTheSiteNameAndBack() {
        load("/article", "The quiet science of tides")
        try {
            ui { container.updateSettings { it.copy(toolbarStyle = ToolbarStyle.FLOATING) } }
            waitFor("the floating toolbar") { container.settings.toolbarStyle == ToolbarStyle.FLOATING }
            compose.waitForIdle()
            swipeAddress(x = 0f, y = 1f)
            waitFor("the pill to shrink to the site name") { menuIsGone() }
            compose.onNodeWithContentDescription("Show toolbar").performClick()
            waitFor("the pill to come back") { !menuIsGone() }
        } finally {
            ui { container.updateSettings { it.copy(toolbarStyle = ToolbarStyle.ISLAND) } }
        }
    }

    @Test
    fun everyMaterialKeepsTheAddressAndMenu() {
        load("/article", "The quiet science of tides")
        val looks = mapOf(
            "glass" to GlassSettings(), "clear" to GlassSettings(transparency = 100), "frosted" to GlassSettings(transparency = 20),
            "no-shadow" to GlassSettings(shadow = false), "solid" to GlassSettings(solid = true),
        )
        try {
            for ((name, look) in looks) {
                ui { container.updateSettings { it.copy(glass = look) } }
                waitFor("the $name toolbar") { container.settings.glass == look }
                compose.onNodeWithContentDescription("Address:", substring = true).assertExists()
                // The island capsule ends in Share; the round ••• beside it is the menu.
                compose.onNodeWithContentDescription("Share").assertExists()
                compose.onNodeWithContentDescription("Menu", substring = true).assertExists()
                screenshot("29-material-$name")
            }
            // Solid shows nothing of what is behind it.
            load("/stripes", "Stripes")
            waitFor("the stripes to be drawn") { pageIsDrawn() }
            screenshot("29-material-solid-over-stripes")
            val bitmap = checkNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
            val piece = address().fetchSemanticsNode().boundsInWindow
            val row = pillBounds().first + (14 * activity.resources.displayMetrics.density).roundToInt()
            val seen = (piece.left.roundToInt()..(piece.left + piece.width * 0.22f).roundToInt()).map { bitmap.getPixel(it, row) }.distinct()
            assertEquals("Colours in a solid pane", 1, seen.size)
        } finally {
            ui { container.updateSettings { it.copy(glass = GlassSettings()) } }
        }
    }

    @Test
    fun holdingTheAddressOffersToCopyAndShareIt() {
        load("/home", "EVO test home")
        address().performTouchInput { longClick() }
        waitForText("Copy link")
        waitForText("QR code")
        screenshot("31-page-actions")
        back()
        waitFor("the sheet to close") { compose.onAllNodesWithText("Copy link").fetchSemanticsNodes().isEmpty() }
    }

    @Test
    fun theStarBookmarksThePageAndTheLoadTimeShows() {
        load("/second", "Second page")
        waitFor("the page to finish") { vm.session.value?.state?.value?.loadMillis != null }
        compose.onNodeWithContentDescription("Add bookmark").performClick()
        waitFor("the filled star") { compose.onAllNodesWithContentDescription("Delete bookmark").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("Delete bookmark").performClick()
        waitFor("the empty star") { compose.onAllNodesWithContentDescription("Add bookmark").fetchSemanticsNodes().isNotEmpty() }
    }

    /** The shrunk toolbar has neither the old styles' Menu button nor the island's Share. */
    private fun menuIsGone() =
        compose.onAllNodesWithContentDescription("Menu").fetchSemanticsNodes().isEmpty() &&
            compose.onAllNodesWithContentDescription("Share").fetchSemanticsNodes().isEmpty()

    private fun address() = compose.onNodeWithContentDescription("Address:", substring = true)

    /** Swipes from the address, sideways by parts of the screen and up or down by multiples of its height. */
    private fun swipeAddress(x: Float, y: Float) {
        compose.onNodeWithContentDescription("Address:", substring = true).performTouchInput {
            val start = Offset(width / 2f, height / 2f)
            val end = start + Offset(x * activity.window.decorView.width, y * height)
            down(start)
            repeat(12) { step -> moveTo(start + (end - start) * ((step + 1) / 12f), delayMillis = 16) }
            up()
        }
        compose.waitForIdle()
    }

    /** Top and bottom of the glass pill on screen. */
    private fun pillBounds(): Pair<Int, Int> {
        val pill = compose.onNodeWithTag("toolbar").fetchSemanticsNode().boundsInWindow
        return pill.top.roundToInt() to pill.bottom.roundToInt()
    }

    private fun pageTop(): Int {
        var top = Int.MAX_VALUE
        ui { findWebView(activity.window.decorView)?.let { top = IntArray(2).also(it::getLocationInWindow)[1] } }
        return top
    }

    private fun pageBottom(): Int {
        var bottom = 0
        ui {
            val page = findWebView(activity.window.decorView)
            if (page != null) bottom = IntArray(2).also(page::getLocationInWindow)[1] + page.height
        }
        return bottom
    }

    private companion object {
        const val CAPTURES = 20

        /** Of the test server's full-height page. */
        const val PAGE_COLOR = 0xFF1F4E79.toInt()
    }
}
