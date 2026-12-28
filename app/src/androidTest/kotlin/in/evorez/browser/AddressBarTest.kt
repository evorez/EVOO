package `in`.evorez.browser

import android.graphics.Color
import android.os.Build
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import `in`.evorez.browser.model.GlassPreset
import `in`.evorez.browser.model.AddressBarSettings
import `in`.evorez.browser.model.PillPosition
import `in`.evorez.browser.model.TabBarPosition
import `in`.evorez.browser.model.AddressBarStyle
import `in`.evorez.browser.ui.browser.TAB_BAR_PLUS_TAG
import `in`.evorez.browser.ui.browser.ADDRESS_BAR_DOT_TAG
import java.io.File
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The floating glass pill over web pages, and the gestures on it. */
@RunWith(AndroidJUnit4::class)
@LargeTest
class AddressBarTest : BrowserTest() {
    @Test
    fun glassPillBlursTheScrollingPageBehindIt() {
        assumeTrue("Blur needs Android 12", Build.VERSION.SDK_INT >= 31)
        // The default blur radius is 1dp now; this checks that real blur mixes the page, so turn it up.
        ui { container.updateSettings { it.withGlass { g -> g.copy(blur = true, blurRadius = 24) } } }
        try {
            load("/stripes", "Stripes")
            waitFor("the page to reach under the pill") { pageBottom() >= pillBounds().second }
            waitFor("the stripes to be drawn") { pageIsDrawn() }
            screenshot("22-glass-over-page")

            // A row inside the pill's top padding, clear of its icons, and one in the page above it.
            val (top, bottom) = pillBounds()
            val bitmap = checkNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
            // Across the address: the page shows sharply between the addressBar's pieces.
            val piece = address().fetchSemanticsNode().boundsInWindow
            val columns = piece.left.roundToInt()..piece.right.roundToInt()
            fun reds(y: Int) = columns.map { Color.red(bitmap.getPixel(it, y)) }
            val above = reds(top - 80)
            val inside = reds(top + 8)
            assertTrue("Stripes should be sharp above the pill: ${above.min()}..${above.max()}", above.max() - above.min() > 180)
            assertTrue("The pill should blur them: ${inside.min()}..${inside.max()} at $top..$bottom", inside.max() - inside.min() < 60)
            val pixel = bitmap.getPixel(piece.center.x.roundToInt(), top + 8)
            assertTrue(
                "The blurred page should show through: ${Integer.toHexString(pixel)}",
                Color.red(pixel) > Color.green(pixel) + 20 && Color.blue(pixel) > Color.green(pixel) + 20,
            )
        } finally {
            ui { container.updateSettings { it.copy(savedGlass = null) } }
        }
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

    @Test
    fun pagesWithBottomBarsKeepThemAboveTheAddressBar() {
        // By default (floatOverPageBars off) the addressBar docks below a
        // page's own fixed bottom bar instead of covering it.
        try {
            load("/fixedbar", "Fixed bar")
            waitFor("the addressBar to dock below the page") { pageBottom() <= pillBounds().first }
            screenshot("23-docked-addressBar")
        } finally {
            ui { container.updateSettings { it.copy(savedAddressBar = null) } }
        }
    }

    @Test
    fun swipingTheAddressBarSwitchesTabsAndOpensThePanelAndOverview() {
        // The page panel is off by default now; this checks it and the overview chain.
        ui { container.updateSettings { it.withAddressBar { bar -> bar.copy(dragToExpand = true) } } }
        ui { container.updateSettings { it.copy(swipeUpOverview = true) } }
        load("/home", "EVO test home")
        openNewTab()
        load("/second", "Second page")

        swipeAddress(x = 0.45f, y = 0f)
        waitForTitle("EVO test home")
        swipeAddress(x = -0.45f, y = 0f)
        waitForTitle("Second page")

        // A short swipe away from the addressBar pulls out the page panel.
        swipeAddress(x = 0f, y = -3f)
        waitForText("All tabs")
        screenshot("24-page-panel")
        back()
        waitFor("the panel to close") { compose.onAllNodesWithText("All tabs").fetchSemanticsNodes().isEmpty() }

        // A long one goes on to all tabs.
        swipeAddress(x = 0f, y = -10f)
        waitForText("Done")
        waitForText("EVO test home")
        screenshot("24-overview-from-swipe")
        ui { container.updateSettings { it.copy(savedAddressBar = null, swipeUpOverview = false) } }
    }

    @Test
    fun scrollingDownTucksTheAddressBarAwayAndScrollingUpBringsItBack() {
        load("/stripes", "Stripes")
        waitFor("the page to reach under the pill") { pageBottom() >= pillBounds().second }
        // Let the page draw before touching it.
        Thread.sleep(1_500)
        val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        val x = device.displayWidth / 2
        val high = device.displayHeight / 3
        val low = device.displayHeight * 2 / 3
        // Swipe again only if the page itself never moved, as when the emulator drops the touch.
        // A page that scrolls under a addressBar that stays put is a failure.
        var scrolled = 0.0
        var swipes = 0
        while (scrolled == 0.0 && swipes < 4) {
            device.swipe(x, low, x, high, 40)
            swipes++
            Thread.sleep(1_000)
            scrolled = evaluate("window.scrollY").toDouble()
        }
        InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")?.let {
            File(it, "device-info-scroll-api${Build.VERSION.SDK_INT}.txt").writeText("AddressBar scroll test: $swipes swipe(s), page moved $scrolled px\n")
        }
        assertTrue("The page never scrolled", scrolled > 0)
        waitFor("the addressBar to tuck away after the page moved $scrolled px") { menuIsGone() }
        screenshot("27-reading")
        device.swipe(x, high, x, low, 40)
        waitFor("the addressBar to come back") {
            compose.onAllNodesWithContentDescription("Toolbar").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun aAddressBarAtTheTopFloatsOverThePageButNotOverSiteHeaders() {
        try {
            ui { container.updateSettings { it.withAddressBar { bar -> bar.copy(position = PillPosition.TOP, floatOverPageBars = false) } } }
            waitFor("the addressBar to move up") { container.settings.addressBar.position == PillPosition.TOP }
            load("/stripes", "Stripes")
            waitFor("the page to reach under the pill") { pageTop() <= pillBounds().first }
            screenshot("25-glass-at-top")
            load("/fixedheader", "Fixed header")
            waitFor("the addressBar to sit above the site header") { pageTop() >= pillBounds().second }
            screenshot("26-docked-at-top")
        } finally {
            ui { container.updateSettings { it.copy(savedAddressBar = null) } }
        }
    }

    @Test
    fun everyAddressBarStyleAndGlassPresetKeepsTheAddressAndMenu() {
        load("/article", "The quiet science of tides")
        try {
            for (style in AddressBarStyle.entries) {
                ui { container.updateSettings { it.withAddressBar { bar -> bar.copy(style = style) } } }
                waitFor("the $style addressBar") { container.settings.addressBar.style == style }
                compose.onNodeWithContentDescription("Address:", substring = true).assertExists()
                compose.onNodeWithContentDescription("Toolbar").assertExists()
                screenshot("28-style-${style.name.lowercase()}")
            }
            ui { container.updateSettings { it.copy(savedAddressBar = null) } }
            waitFor("the default addressBar") { container.settings.addressBar.style == AddressBarStyle.ISLANDS }
            for (preset in GlassPreset.entries) {
                ui { container.updateSettings { it.withGlass { preset.glass } } }
                waitFor("the $preset glass") { container.settings.glass == preset.glass }
                screenshot("29-glass-${preset.name.lowercase()}")
            }
        } finally {
            ui { container.updateSettings { it.copy(savedAddressBar = null, savedGlass = null) } }
        }
    }

    @Test
    fun doubleTappingShrinksTheAddressBarToADotUntilItIsTapped() {
        load("/home", "EVO test home")
        address().performTouchInput { doubleClick() }
        waitFor("the dot") { compose.onAllNodesWithTag(ADDRESS_BAR_DOT_TAG).fetchSemanticsNodes().isNotEmpty() }
        assertTrue("The addressBar should be gone", compose.onAllNodesWithTag("toolbar").fetchSemanticsNodes().isEmpty())
        screenshot("30-dot")
        compose.onNodeWithTag(ADDRESS_BAR_DOT_TAG).performTouchInput { click() }
        waitFor("the addressBar to come back") { compose.onAllNodesWithTag("toolbar").fetchSemanticsNodes().isNotEmpty() }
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
    fun theAddressBarDocksAtTheTopAndBottomAndNeverFloatsFree() {
        try {
            load("/stripes", "Stripes")
            // EVO-09: free-floating placement is retired — the bar docks to
            // an edge. Even a saved FREE placement reads back at the bottom
            // (decode migration), and TOP placement moves the pill up.
            ui {
                container.updateSettings {
                    it.copy(savedAddressBar = AddressBarSettings(position = PillPosition.FREE))
                }
            }
            waitFor("the saved FREE placement to dock at the bottom") {
                container.settings.addressBar.position == PillPosition.BOTTOM
            }
            val bottomTop = pillBounds().first

            ui {
                container.updateSettings {
                    it.copy(savedAddressBar = AddressBarSettings(position = PillPosition.TOP))
                }
            }
            waitFor("the addressBar to dock at the top") {
                container.settings.addressBar.position == PillPosition.TOP
            }
            waitFor("the addressBar to move to the top") { pillBounds().first < bottomTop - 200 }
            screenshot("32-docked-addressBar")
        } finally {
            ui { container.updateSettings { it.copy(savedAddressBar = null) } }
        }
    }

    @Test
    fun theTabBarSwitchesTabsAddsThemAndClosesThem() {
        load("/home", "EVO test home")
        openNewTab()
        load("/second", "Second page")
        try {
            // Tabs from earlier tests are still open with the same titles, so pick this
            // test's by id (they are the newest) and tap by tag, as a finger would.
            val home = vm.tabs.value.tabs.filter { it.title == "EVO test home" }.maxBy { it.createdAt }
            val second = vm.tabs.value.tabs.filter { it.title == "Second page" }.maxBy { it.createdAt }
            ui { container.updateSettings { it.withTabBar { bar -> bar.copy(enabled = true, position = TabBarPosition.BOTTOM) } } }
            waitFor("the tab bar") { container.settings.tabBar.enabled && container.settings.tabBar.position == TabBarPosition.BOTTOM }
            waitFor("the tabs in the bar") {
                compose.onAllNodesWithTag("tabbar-tab-" + home.id).fetchSemanticsNodes().isNotEmpty() &&
                    compose.onAllNodesWithTag("tabbar-tab-" + second.id).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithTag("tabbar-tab-" + home.id).performTouchInput { click() }
            waitForTitle("EVO test home")
            compose.onNodeWithContentDescription("Current tab: EVO test home").assertExists()

            // The + makes a new tab, as every other new-tab button does. A real touch,
            // not the semantics click: the bar's own hold gesture watches touches first.
            // Tabs are not reset between tests, so count relative to what is open now.
            val before = vm.tabs.value.visibleTabs.size
            compose.onNodeWithTag(TAB_BAR_PLUS_TAG).performTouchInput { click() }
            waitFor("a new tab from the +") { vm.tabs.value.visibleTabs.size == before + 1 }
            screenshot("34-tab-bar")
            back()
            waitFor("the tab bar to come back") { compose.onAllNodesWithTag("toolbar").fetchSemanticsNodes().isNotEmpty() }

            // The × on the current tab closes it.
            compose.onNodeWithContentDescription("Close tab:", substring = true).performClick()
            waitFor("the new tab to close") { vm.tabs.value.visibleTabs.size == before }
        } finally {
            ui { container.updateSettings { it.copy(savedAddressBar = null, savedTabBar = null) } }
        }
    }

    @Test
    fun theTabBarDocksToEveryEdgeWhenCarriedThere() {
        load("/stripes", "Stripes")
        try {
            ui { container.updateSettings { it.withTabBar { bar -> bar.copy(enabled = true, position = TabBarPosition.BOTTOM) } } }
            waitFor("the tab bar at the bottom") {
                container.settings.tabBar.enabled && container.settings.tabBar.position == TabBarPosition.BOTTOM
            }
            val width = activity.window.decorView.width.toFloat()
            val height = activity.window.decorView.height.toFloat()

            carryTabBar(-width / 2f, -height * 0.1f)
            waitFor("the tab bar to dock at the left") { container.settings.tabBar.position == TabBarPosition.LEFT }
            screenshot("35-tab-bar-left")

            carryTabBar(width * 0.3f, -height * 0.45f)
            waitFor("the tab bar to dock at the top") { container.settings.tabBar.position == TabBarPosition.TOP }
            screenshot("36-tab-bar-top")

            carryTabBar(width * 0.3f, height * 0.45f)
            waitFor("the tab bar to dock at the right") { container.settings.tabBar.position == TabBarPosition.RIGHT }
            screenshot("37-tab-bar-right")

            carryTabBar(-width * 0.3f, height * 0.45f)
            waitFor("the tab bar to dock at the bottom") { container.settings.tabBar.position == TabBarPosition.BOTTOM }
            screenshot("38-tab-bar-bottom")
        } finally {
            ui { container.updateSettings { it.copy(savedAddressBar = null, savedTabBar = null) } }
        }
    }

    /** Holds a tab, then drags the whole bar [dx] by [dy] pixels across the screen. */
    private fun carryTabBar(dx: Float, dy: Float) {
        // A side-docked bar rests as a slim line; tap it back out before carrying it.
        val handle = compose.onAllNodesWithContentDescription("Show tab bar")
        if (handle.fetchSemanticsNodes().isNotEmpty()) handle.onFirst().performClick()
        compose.onNodeWithContentDescription("Current tab:", substring = true).performTouchInput {
            down(center)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100)
            repeat(12) { moveBy(Offset(dx / 12, dy / 12), delayMillis = 16) }
            up()
        }
        compose.waitForIdle()
    }

    @Test
    fun theStarBookmarksThePageAndTheLoadTimeShows() {
        // Both are off by default now; this checks them switched on.
        ui { container.updateSettings { it.withAddressBar { bar -> bar.copy(showBookmarkStar = true, showLoadTime = true) } } }
        load("/second", "Second page")
        waitFor("the page to finish") { vm.session.value?.state?.value?.loadMillis != null }
        compose.onNodeWithContentDescription("Add bookmark").performClick()
        waitFor("the filled star") { compose.onAllNodesWithContentDescription("Delete bookmark").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("Delete bookmark").performClick()
        waitFor("the empty star") { compose.onAllNodesWithContentDescription("Add bookmark").fetchSemanticsNodes().isNotEmpty() }
        ui { container.updateSettings { it.copy(savedAddressBar = null) } }
    }

    private fun menuIsGone() = compose.onAllNodesWithContentDescription("Toolbar").fetchSemanticsNodes().isEmpty()

    private fun address() = compose.onNodeWithContentDescription("Address:", substring = true)

    /** Holds the address, then drags it [distance] pixels down the screen. */
    private fun carryAddress(distance: Float) {
        address().performTouchInput {
            down(center)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100)
            repeat(12) { moveBy(Offset(0f, distance / 12), delayMillis = 16) }
            up()
        }
        compose.waitForIdle()
    }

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
    }
}
