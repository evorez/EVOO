package `in`.evorez.browser

import android.Manifest
import android.graphics.Bitmap
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import `in`.evorez.browser.browser.BrowserViewModel
import `in`.evorez.browser.model.DownloadRecord
import `in`.evorez.browser.model.HistoryEntry
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.rules.TestRule
import org.junit.rules.Timeout

/** Drives the real app on a device against [TestServer]. */
abstract class BrowserTest {
    /** A hung test fails with its stack trace instead of stalling the whole run. */
    @get:Rule(order = -1)
    val timeout: TestRule = Timeout(4, TimeUnit.MINUTES)

    @get:Rule(order = 0)
    val permissions: TestRule = when {
        Build.VERSION.SDK_INT >= 33 -> GrantPermissionRule.grant(Manifest.permission.POST_NOTIFICATIONS)
        // Before Android 10, saving a download needs storage access.
        Build.VERSION.SDK_INT <= 28 -> GrantPermissionRule.grant(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        else -> TestRule { base, _ -> base }
    }

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    protected lateinit var server: TestServer
    protected val activity by lazy { compose.activity }
    protected val container: AppContainer by lazy { (activity.application as EvoApplication).container }
    protected val vm: BrowserViewModel by lazy {
        val host = activity
        compose.runOnUiThread { ViewModelProvider(host)[BrowserViewModel::class.java] }
    }

    @Before
    fun prepare() {
        // A "System UI isn't responding" dialog from before the run would swallow every touch.
        UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()).findObject(By.res("android", "aerr_wait"))?.click()
        server = TestServer()
        // The welcome has a test of its own; everywhere else it has been seen.
        // EVO2-15: menu entries open Evo Popup panels by default; instrumented
        // flows exercise the full-page destinations (popup-on is covered by
        // the Batch 2 device checks in EVO-BATCH-2-PENDING.md).
        ui { container.updateSettings { it.copy(onboardingDone = true, evoPopup = false) } }
        waitFor("the welcome to be done") { container.settingsOrNull.value?.onboardingDone == true }
        waitFor("the session to be restored") { vm.restored }
        // Clean slate: restored tabs and the active profile from earlier
        // tests leak in otherwise (the emulator keeps app data, and test
        // order is not ours to rely on). Close every profile's tabs, then
        // settle back in the main profile.
        ui {
            (listOf("") + container.settings.profiles.map { it.id }).forEach { profileId ->
                vm.switchProfile(profileId)
                vm.closeAll(private = false)
            }
            vm.closeAll(private = true)
            vm.switchProfile("")
        }
        openNewTab()
    }

    @After
    fun tearDown() {
        server.close()
    }

    protected fun ui(block: () -> Unit) {
        compose.runOnUiThread(block)
    }

    protected fun waitFor(what: String, timeout: Long = 30_000, condition: () -> Boolean) {
        compose.waitUntil(what, timeout, condition)
    }

    protected fun openNewTab(private: Boolean = false) {
        ui { vm.newTab(private = private) }
        compose.waitForIdle()
    }

    protected fun pageTitle(): String = vm.session.value?.state?.value?.title.orEmpty()

    /** Waits for split view; on timeout the failure carries the VM state that
     *  produced it (bare condition timeouts hide whether the split was torn
     *  down, never entered, or its second session never materialized). */
    protected fun waitForSplitShowing() {
        try {
            waitFor("the split to be showing") { vm.splitState != null }
        } catch (e: ComposeTimeoutException) {
            val state = vm.tabs.value
            throw AssertionError(
                "Split never showed. split=${vm.splitState} " +
                    "supported=${vm.profilesSupported} restored=${vm.restored} " +
                    "selected=${state.selectedId} session=${vm.session.value != null} " +
                    "secondary=${vm.secondarySession.value != null} " +
                    "tabs=${state.tabs.map { "${it.id}:${it.profileId}:${it.url}" }}",
                e,
            )
        }
    }

    protected fun waitForTitle(title: String) {
        try {
            waitFor("a page titled \"$title\"") { pageTitle() == title }
        } catch (e: ComposeTimeoutException) {
            val tab = vm.tabs.value.selected
            val page = vm.session.value?.state?.value
            throw AssertionError("No page titled \"$title\". Tab: ${tab?.title} ${tab?.url}; page: ${page?.title} ${page?.url}", e)
        }
    }

    /** Runs [script] in the current page and returns its result as JSON. */
    protected fun evaluate(script: String): String {
        var result: String? = null
        var done = false
        ui {
            vm.session.value!!.evaluate(script) {
                result = it
                done = true
            }
        }
        waitFor("a script result") { done }
        return result.orEmpty()
    }

    /** A real touch on an element of the page, so that the page sees a user gesture. */
    protected fun tapElement(id: String) {
        waitFor("the page to load") { vm.session.value?.state?.value?.loading == false }
        Thread.sleep(1_000)
        evaluate("window.__tapped = false; document.addEventListener('click', function(){ window.__tapped = true }, true)")
        val box = JSONArray(
            evaluate(
                "(function(){var r=document.getElementById('$id').getBoundingClientRect();" +
                    "return [r.left+r.width/2,r.top+r.height/2,window.innerWidth]})()",
            ),
        )
        var x = 0
        var y = 0
        ui {
            val page = checkNotNull(findWebView(activity.window.decorView)) { "No page is on screen" }
            val origin = IntArray(2).also(page::getLocationOnScreen)
            val scale = page.width / box.getDouble(2)
            x = origin[0] + (box.getDouble(0) * scale).toInt()
            y = origin[1] + (box.getDouble(1) * scale).toInt()
        }
        // A software renderer can be slow to draw its first frame and drop a touch that
        // comes before it, so touch again if the page never saw a click.
        for (attempt in 1..3) {
            UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()).click(x, y)
            compose.waitForIdle()
            Thread.sleep(1_500)
            // Anything but "false" means it was clicked, or another page replaced it.
            if (evaluate("window.__tapped") != "false") return
        }
    }

    protected fun findWebView(view: View): WebView? = when {
        view is WebView && view.isShown && view.width > 0 -> view
        view is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { findWebView(view.getChildAt(it)) }
        else -> null
    }

    /** Waits until the current tab has a preview that shows the page, not a blank sheet. */
    protected fun waitForThumbnail() {
        waitFor("a preview of the page") {
            var drawn = false
            ui {
                vm.captureThumbnail()
                drawn = vm.tabs.value.selectedId?.let { vm.thumbnails[it] }?.let(::hasContent) == true
            }
            drawn
        }
    }

    private fun hasContent(bitmap: Bitmap): Boolean {
        val background = bitmap.getPixel(0, 0)
        for (y in 0 until bitmap.height step 2) {
            for (x in 0 until bitmap.width step 2) if (bitmap.getPixel(x, y) != background) return true
        }
        return false
    }

    /** Loads [path] from the test server in the current tab. */
    protected fun load(path: String, title: String) = loadUrl(server.url(path), title)

    /** Loads an absolute [url] in the current tab, retrying once if the
     *  first navigation stalls (cold-start emulator flakes). */
    protected fun loadUrl(url: String, title: String) {
        ui { vm.load(url) }
        try {
            waitForTitle(title)
        } catch (e: AssertionError) {
            // Cold-start flakes (notably API 36 emulators) can leave the
            // first navigation stuck on the new-tab page; retry once.
            ui { vm.load(url) }
            waitForTitle(title)
        }
    }

    protected fun typeAddress(text: String) {
        compose.onNodeWithContentDescription("Address:", substring = true).performClick()
        waitFor("the address editor") { compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(hasSetTextAction()).performTextReplacement(text)
        compose.onNode(hasSetTextAction()).performImeAction()
    }

    protected fun back() {
        ui { activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    /** Clicks the clickable node showing [text], scrolling to it first when needed. */
    protected fun tap(text: String) {
        // Slow emulators can lag a recomposition: wait for the node instead of tapping a stale tree.
        waitFor("the clickable text \"$text\"") {
            compose.onAllNodes(hasText(text) and hasClickAction()).fetchSemanticsNodes().isNotEmpty()
        }
        val node = compose.onNode(hasText(text) and hasClickAction())
        runCatching { node.performScrollTo() }
        node.performClick()
        compose.waitForIdle()
    }

    protected fun tapIcon(description: String) {
        waitFor("the icon \"$description\"") {
            compose.onAllNodesWithContentDescription(description).fetchSemanticsNodes().isNotEmpty()
        }
        val node = compose.onNodeWithContentDescription(description)
        runCatching { node.performScrollTo() }
        node.performClick()
        compose.waitForIdle()
    }

    protected fun openMenu() {
        tapIcon("Toolbar")
        waitForText("Privacy dashboard")
    }

    protected fun waitForText(text: String) = waitFor("the text \"$text\"") {
        compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
    }

    protected fun history(): List<HistoryEntry> = runBlocking { container.history.observe("", 500).first() }

    protected fun downloads(): List<DownloadRecord> = runBlocking { container.downloads.records.first() }

    /** Saved as additional test output, which the build pulls off the device. */
    protected fun screenshot(name: String) {
        compose.waitForIdle()
        // Let the page finish loading, then give the WebView a moment to paint it.
        val deadline = System.currentTimeMillis() + 10_000
        while (vm.session.value?.state?.value?.loading == true && System.currentTimeMillis() < deadline) Thread.sleep(100)
        Thread.sleep(1_000)
        // The test clock only draws what has changed meanwhile when asked to sync again.
        compose.waitForIdle()
        Thread.sleep(250)
        val directory = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir") ?: return
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot() ?: return
        File(directory, "$name-api${Build.VERSION.SDK_INT}.png").outputStream().use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
