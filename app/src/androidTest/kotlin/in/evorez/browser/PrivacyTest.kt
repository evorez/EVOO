package `in`.evorez.browser

import android.view.WindowManager
import android.webkit.WebView
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import `in`.evorez.browser.blocking.BlockerManager
import `in`.evorez.browser.browser.Prompt
import `in`.evorez.browser.model.DownloadStatus
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
    fun privateDownloadsAreListedOnlyWhilePrivateTabsAreUnlocked() {
        assumeTrue("This WebView has no separate profiles", container.engine.capabilities.privateProfiles)
        ui { container.updateSettings { it.copy(privateTabLock = true) } }
        waitFor("the private tab lock") { container.settings.privateTabLock }
        try {
            ui { activity.privateUnlocked = true }
            openNewTab(private = true)
            val url = server.url("/secret.txt")
            ui { vm.load(url) }
            waitFor("the download prompt") { vm.prompts.any { it is Prompt.Download } }
            compose.onNode(hasText("Download") and hasClickAction()).performClick()
            waitFor("the finished download") {
                downloads().any { it.url == url && it.status == DownloadStatus.COMPLETED }
            }

            openNewTab(private = false)
            openMenu()
            tap("Downloads")
            waitForText("evo-secret")
            // As after leaving EVO and coming back.
            ui { activity.privateUnlocked = false }
            waitFor("the private download to be hidden") {
                compose.onAllNodesWithText("evo-secret", substring = true).fetchSemanticsNodes().isEmpty()
            }
        } finally {
            ui { container.updateSettings { it.copy(privateTabLock = false) } }
        }
    }

    @Test
    fun privatePagesQuestionsWaitForPrivateTabs() {
        assumeTrue("This WebView has no separate profiles", container.engine.capabilities.privateProfiles)
        openNewTab(private = true)
        load("/second", "Second page")
        evaluate("setTimeout(function(){ alert('private-only words') }, 0)")
        waitForText("private-only words")

        ui { vm.setPrivateMode(false) }
        waitFor("the dialog to wait for private tabs") {
            compose.onAllNodesWithText("private-only words", substring = true).fetchSemanticsNodes().isEmpty()
        }
        ui { vm.setPrivateMode(true) }
        waitForText("private-only words")
        tap("OK")
        waitFor("the dialog to be answered") { vm.prompts.isEmpty() }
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

    // EVO2-10: Evo Shield ships on. Ads and trackers are both blocked from
    // the bundled baseline lists, before any downloaded list lands.
    @Test
    fun adsAndTrackersAreBlocked() {
        waitFor("the built-in filters") { container.blocker.engine.value.networkRuleCount > 0 }
        assertTrue(
            "user rules must not compile: ${container.blocker.engine.value.statsBySource.keys}",
            container.blocker.engine.value.statsBySource.keys.none { it.contains("user", ignoreCase = true) },
        )
        load("/ads", "Ads page")
        try {
            waitFor("blocked ads and trackers") { vm.adsOnPage() >= 1 && vm.trackersOnPage() >= 1 }
        } catch (e: ComposeTimeoutException) {
            throw AssertionError("Blocked: ${vm.adsOnPage()} ads, ${vm.trackersOnPage()} trackers", e)
        }
        tapIcon("Toolbar")
        screenshot("06-menu")
    }

    // EVO2-10: the shield master switch is the off switch — with it off, the
    // same ad request goes through. Settings are restored either way.
    @Test
    fun shieldOffLetsAdsLoad() {
        waitFor("the built-in filters") { container.blocker.engine.value.networkRuleCount > 0 }
        kotlinx.coroutines.runBlocking {
            container.settingsStore.update { it.copy(shieldEnabled = false) }
        }
        try {
            load("/ads", "Ads page")
            Thread.sleep(2_000)
            assertEquals(0, vm.adsOnPage())
        } finally {
            kotlinx.coroutines.runBlocking {
                container.settingsStore.update { it.copy(shieldEnabled = true) }
            }
        }
    }

    private fun writeDeviceInfo() {
        val directory = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir") ?: return
        val webView = WebView.getCurrentWebViewPackage()
        File(directory, "device-info-api${android.os.Build.VERSION.SDK_INT}.txt").writeText(
            "WebView ${webView?.packageName} ${webView?.versionName}\n${container.engine.capabilities}\n",
        )
    }
}
