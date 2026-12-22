package `in`.evorez.browser

import android.Manifest
import android.graphics.Bitmap
import android.os.Build
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import `in`.evorez.browser.browser.BrowserViewModel
import `in`.evorez.browser.model.DownloadRecord
import `in`.evorez.browser.model.HistoryEntry
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.rules.TestRule

/** Drives the real app on a device against [TestServer]. */
abstract class BrowserTest {
    @get:Rule(order = 0)
    val permissions: TestRule = if (Build.VERSION.SDK_INT >= 33) {
        GrantPermissionRule.grant(Manifest.permission.POST_NOTIFICATIONS)
    } else {
        TestRule { base, _ -> base }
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
        server = TestServer()
        waitFor("the session to be restored") { vm.restored }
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

    protected fun waitForTitle(title: String) = waitFor("a page titled \"$title\" (now \"${pageTitle()}\")") { pageTitle() == title }

    /** Loads [path] from the test server in the current tab. */
    protected fun load(path: String, title: String) {
        val url = server.url(path)
        ui { vm.load(url) }
        waitForTitle(title)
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
        val node = compose.onNode(hasText(text) and hasClickAction())
        runCatching { node.performScrollTo() }
        node.performClick()
        compose.waitForIdle()
    }

    protected fun tapIcon(description: String) {
        val node = compose.onNodeWithContentDescription(description)
        runCatching { node.performScrollTo() }
        node.performClick()
        compose.waitForIdle()
    }

    protected fun openMenu() {
        tapIcon("Menu")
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
        // Give the WebView a moment to paint what it has loaded.
        Thread.sleep(700)
        val directory = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir") ?: return
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot() ?: return
        File(directory, "$name-api${Build.VERSION.SDK_INT}.png").outputStream().use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
