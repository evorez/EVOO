package `in`.evorez.browser

import android.view.WindowManager
import android.webkit.WebView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@LargeTest
class PrivacyTest : BrowserTest() {
    @Test
    fun privateTabsLeaveNoHistory() {
        assumeTrue("This WebView has no separate profiles", container.engine.capabilities.privateProfiles)
        val normal = server.url("/second?normal=${System.nanoTime()}")
        ui { vm.load(normal) }
        waitForTitle("Second page")
        waitFor("the normal visit to be recorded") { history().any { it.url == normal } }

        openNewTab(private = true)
        // Private tabs block screenshots by default, so this one comes out black.
        waitFor("screenshot blocking") { screenIsSecure() }
        screenshot("05-private-tab")
        val secret = server.url("/second?private=${System.nanoTime()}")
        ui { vm.load(secret) }
        waitForTitle("Second page")
        // History is written asynchronously; allow the same time the normal visit needed, and more.
        Thread.sleep(2_000)
        assertFalse(history().any { it.url == secret })

        openNewTab(private = false)
        waitFor("screenshots to be allowed again") { !screenIsSecure() }
    }

    private fun screenIsSecure(): Boolean {
        var secure = false
        ui { secure = activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0 }
        return secure
    }

    @Test
    fun privateTabsDoNotShareCookies() {
        writeDeviceInfo()
        assumeTrue("This WebView has no separate profiles", container.engine.capabilities.privateProfiles)
        load("/login", "Signed in")
        load("/whoami", "cookie: session=evo-test")

        openNewTab(private = true)
        load("/whoami", "cookie: none")
    }

    @Test
    fun adsAndTrackersAreBlocked() {
        waitFor("the built-in filters") { container.blocker.engine.value.networkRuleCount > 0 }
        load("/ads", "Ads page")
        waitFor("blocked requests (ads ${vm.adsOnPage()}, trackers ${vm.trackersOnPage()})") {
            vm.adsOnPage() >= 1 && vm.trackersOnPage() >= 1
        }
        tapIcon("Menu")
        screenshot("06-menu")
    }

    private fun writeDeviceInfo() {
        val directory = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir") ?: return
        val webView = WebView.getCurrentWebViewPackage()
        File(directory, "device-info-api${android.os.Build.VERSION.SDK_INT}.txt").writeText(
            "WebView ${webView?.packageName} ${webView?.versionName}\n${container.engine.capabilities}\n",
        )
    }
}
