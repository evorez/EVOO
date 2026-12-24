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
            tapIcon("Downloads")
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

    @Test
    fun adsAndTrackersAreBlocked() {
        waitFor("the built-in filters") { container.blocker.engine.value.networkRuleCount > 0 }
        load("/ads", "Ads page")
        try {
            waitFor("blocked requests") { vm.adsOnPage() >= 1 && vm.trackersOnPage() >= 1 }
        } catch (e: ComposeTimeoutException) {
            throw AssertionError("Blocked: ${vm.adsOnPage()} ads, ${vm.trackersOnPage()} trackers", e)
        }
        tapIcon("Menu")
        screenshot("06-menu")
    }

    @Test
    fun blockedRequestsNeverLeaveAndElementsAreHidden() {
        val rules = "/fixtures/evo-banner.png\n||localhost^*/evo-spy.js\$third-party\n127.0.0.1##.evo-sponsored"
        ui { container.updateSettings { it.copy(userRules = rules) } }
        try {
            waitFor("the rules to compile") {
                container.blocker.engine.value.statsBySource[BlockerManager.USER_RULES]?.network == 2
            }
            load("/fixtures", "Blocking fixtures")
            waitFor("the allowed scripts") { evaluate("window.firstParty === true && window.partner === true") == "true" }
            waitFor("the sponsored box to be hidden") { display("sponsored") == "\"none\"" }
            assertEquals("\"block\"", display("content"))
            assertTrue(server.requests.toString(), "/fixtures/evo-banner.png" !in server.requests)
            assertTrue(server.requests.toString(), "/fixtures/evo-spy.js" !in server.requests)
            assertEquals("false", evaluate("window.spy === true"))
            waitFor("the banner and script to be counted") { vm.adsOnPage() >= 2 }

            // With blocking off for this site, the page reloads with everything.
            server.requests.clear()
            ui { vm.setSiteBlocking("127.0.0.1", false) }
            waitFor("everything to load: ${server.requests}") {
                "/fixtures/evo-banner.png" in server.requests && "/fixtures/evo-spy.js" in server.requests
            }
            waitFor("the sponsored box to be shown") { display("sponsored") == "\"block\"" }
        } finally {
            ui {
                vm.setSiteBlocking("127.0.0.1", true)
                container.updateSettings { it.copy(userRules = "") }
            }
        }
    }

    /** Pages, and ad-block tests among them, tell a blocked request by its failing. */
    @Test
    fun blockedRequestsFailInThePage() {
        ui { container.updateSettings { it.copy(userRules = "||localhost^*/evo-spy.js\$third-party") } }
        try {
            waitFor("the rule to compile") { container.blocker.engine.value.statsBySource[BlockerManager.USER_RULES]?.network == 1 }
            load("/fixtures", "Blocking fixtures")
            assertEquals("\"failed\"", fetched("http://localhost:${server.port}/fixtures/evo-spy.js"))
            assertEquals("\"answered\"", fetched("http://localhost:${server.port}/fixtures/evo-partner.js"))
        } finally {
            ui { container.updateSettings { it.copy(userRules = "") } }
        }
    }

    private fun fetched(url: String): String {
        evaluate(
            "window.__result = ''; fetch('$url', {method: 'HEAD', mode: 'no-cors'})" +
                ".then(function(){ window.__result = 'answered' }, function(){ window.__result = 'failed' })",
        )
        waitFor("the request to end") { evaluate("window.__result") != "\"\"" }
        return evaluate("window.__result")
    }

    /** The public ad-block test itself, where the emulator can reach it. Its score is recorded, along with a picture. */
    @Test
    fun theAdBlockTestSiteFindsEverythingBlocked() {
        assumeTrue("The old WebView never rests on this page, which the test rule waits for", android.os.Build.VERSION.SDK_INT >= 31)
        assumeTrue("No filters", container.blocker.engine.value.networkRuleCount > 0)
        ui { vm.load("https://adblock.turtlecute.org/") }
        val loaded = runCatching { waitFor("the test site", timeout = 40_000) { pageTitle().contains("block", ignoreCase = true) } }.isSuccess
        assumeTrue("The test site can't be reached", loaded)
        val counts = "(document.body.innerText.match(/\\d+ (not )?blocked/g) || []).join(', ')"
        var last = ""
        runCatching {
            waitFor("the test to finish", timeout = 90_000) {
                val now = evaluate(counts)
                Thread.sleep(3_000)
                (now.length > 2 && now == last).also { last = now }
            }
        }
        screenshot("35-ad-block-test")
        InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")?.let {
            File(it, "device-info-adblock-api${android.os.Build.VERSION.SDK_INT}.txt").writeText("adblock.turtlecute.org: $last\n")
        }
        assertTrue("The test site found: $last", Regex("(^|\\D)0 not blocked").containsMatchIn(last))
    }

    private fun display(id: String) =
        evaluate("(function(){var e=document.getElementById('$id');return e?getComputedStyle(e).display:''})()")

    private fun writeDeviceInfo() {
        val directory = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir") ?: return
        val webView = WebView.getCurrentWebViewPackage()
        File(directory, "device-info-api${android.os.Build.VERSION.SDK_INT}.txt").writeText(
            "WebView ${webView?.packageName} ${webView?.versionName}\n${container.engine.capabilities}\n",
        )
    }
}
