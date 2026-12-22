package `in`.evorez.browser

import android.graphics.Color
import android.os.Build
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import kotlin.math.roundToInt
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The floating glass pill over web pages, and the gestures on it. */
@RunWith(AndroidJUnit4::class)
@LargeTest
class ToolbarTest : BrowserTest() {
    @Test
    fun glassPillBlursTheScrollingPageBehindIt() {
        assumeTrue("Blur needs Android 12", Build.VERSION.SDK_INT >= 31)
        load("/stripes", "Stripes")
        waitFor("the page to reach under the pill") { pageBottom() >= pillBounds().second }
        screenshot("22-glass-over-page")

        // A row inside the pill's top padding, clear of its icons, and one in the page above it.
        val (top, bottom) = pillBounds()
        val bitmap = checkNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
        val columns = (bitmap.width / 5 until bitmap.width * 4 / 5)
        fun reds(y: Int) = columns.map { Color.red(bitmap.getPixel(it, y)) }
        val above = reds(top - 80)
        val inside = reds(top + 6)
        assertTrue("Stripes should be sharp above the pill: ${above.min()}..${above.max()}", above.max() - above.min() > 180)
        assertTrue("The pill should blur them: ${inside.min()}..${inside.max()} at $top..$bottom", inside.max() - inside.min() < 60)
        val pixel = bitmap.getPixel(bitmap.width / 2, top + 6)
        assertTrue(
            "The blurred page should show through: ${Integer.toHexString(pixel)}",
            Color.red(pixel) > Color.green(pixel) + 20 && Color.blue(pixel) > Color.green(pixel) + 20,
        )
    }

    @Test
    fun pagesWithBottomBarsKeepThemAboveTheToolbar() {
        load("/fixedbar", "Fixed bar")
        waitFor("the toolbar to dock below the page") { pageBottom() <= pillBounds().first }
        screenshot("23-docked-toolbar")
    }

    @Test
    fun swipingTheToolbarSwitchesTabsAndOpensTheOverview() {
        load("/home", "EVO test home")
        openNewTab()
        load("/second", "Second page")

        swipeAddress(x = 1.5f, y = 0f)
        waitForTitle("EVO test home")
        swipeAddress(x = -1.5f, y = 0f)
        waitForTitle("Second page")

        swipeAddress(x = 0f, y = -4f)
        waitForText("EVO test home")
        screenshot("24-overview-from-swipe")
    }

    /** Swipes from the address by multiples of its size. */
    private fun swipeAddress(x: Float, y: Float) {
        compose.onNodeWithContentDescription("Address:", substring = true).performTouchInput {
            val start = Offset(width / 2f, height / 2f)
            val end = start + Offset(x * width, y * height)
            down(start)
            repeat(12) { step -> moveTo(start + (end - start) * ((step + 1) / 12f), delayMillis = 16) }
            up()
        }
        compose.waitForIdle()
    }

    /** Top and bottom of the pill on screen, taken from its menu button plus the pill's padding. */
    private fun pillBounds(): Pair<Int, Int> {
        val button = compose.onNodeWithContentDescription("Menu").fetchSemanticsNode().boundsInWindow
        val padding = 4 * activity.resources.displayMetrics.density
        return (button.top - padding).roundToInt() to (button.bottom + padding).roundToInt()
    }

    private fun pageBottom(): Int {
        var bottom = 0
        ui {
            val page = findWebView(activity.window.decorView)
            if (page != null) bottom = IntArray(2).also(page::getLocationInWindow)[1] + page.height
        }
        return bottom
    }
}
