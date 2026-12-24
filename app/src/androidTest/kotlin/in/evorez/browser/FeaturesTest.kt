package `in`.evorez.browser

import android.app.Notification
import android.app.NotificationManager
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import android.os.SystemClock
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.core.net.toUri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import `in`.evorez.browser.browser.Prompt
import `in`.evorez.browser.engine.DownloadRequest
import `in`.evorez.browser.model.DownloadStatus
import `in`.evorez.browser.model.TabOverviewStyle
import `in`.evorez.browser.navigation.UrlDisplay
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@LargeTest
class FeaturesTest : BrowserTest() {
    @Test
    fun downloadIsConfirmedAndSaved() {
        val url = server.url("/report.txt")
        ui { vm.load(url) }
        waitFor("the download prompt") { vm.prompts.any { it is Prompt.Download } }
        // The file didn't become a page: the new tab still shows the new tab page.
        waitFor("the new tab page") { UrlDisplay.isNewTab(vm.tabs.value.selected?.url.orEmpty()) }
        screenshot("07-download-prompt")
        compose.onNode(hasText("Download") and hasClickAction()).performClick()
        waitFor("the finished download") {
            downloads().any { it.url == url && it.status == DownloadStatus.COMPLETED }
        }
        openMenu()
        tapIcon("Downloads")
        waitForText("evo-report")
        screenshot("08-downloads")
    }

    @Test
    fun downloadLinksKeepThePageAndTheirPrompt() {
        load("/files", "Files")
        val page = server.url("/files")
        val tab = vm.tabs.value.selectedId
        val count = vm.tabs.value.tabs.size

        // A link that opens a new tab: the tab closes again, and the question stays.
        tapElement("popup")
        waitFor("the download prompt") { vm.prompts.any { it is Prompt.Download } }
        waitFor("the extra tab to close") { vm.tabs.value.tabs.size == count && vm.tabs.value.selectedId == tab }
        cancelDownload()

        tapElement("direct")
        waitFor("the download prompt") { vm.prompts.any { it is Prompt.Download } }
        waitFor("the page to stay") { vm.tabs.value.selected?.url == page && pageTitle() == "Files" }
        cancelDownload()
    }

    private fun cancelDownload() {
        compose.onNode(hasText("Cancel") and hasClickAction()).performClick()
        compose.waitForIdle()
        waitFor("the prompt to close") { vm.prompts.none { it is Prompt.Download } }
    }

    @Test
    fun playingMediaGetsSystemControls() {
        assumeTrue("This WebView can't report playback", container.engine.capabilities.mediaBridge)
        ui { container.updateSettings { it.copy(backgroundPlayback = true) } }
        waitFor("background playback to be on") { container.settings.backgroundPlayback }
        try {
            load("/media", "Tone")
            tapElement("play")
            waitFor("playback to reach system controls") { container.media.current.value?.playing == true }

            // Leaving EVO keeps it playing, with controls in a notification. Compose
            // can't be waited on while EVO is in the background, so poll instead.
            val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
            device.pressHome()
            poll("the media notification") { mediaNotification()?.actions?.isNotEmpty() == true }
            Thread.sleep(1_000)
            assertTrue(container.media.current.value?.playing == true)

            mediaNotification()!!.actions.first().actionIntent.send()
            poll("playback to pause") { container.media.current.value?.playing == false }

            // Unplugged headphones pause it too.
            onMainThread { container.media.command("play") }
            poll("playback to resume") { container.media.current.value?.playing == true }
            onMainThread { container.media.onBecomingNoisy() }
            poll("unplugged headphones to pause it") { container.media.current.value?.playing == false }

            reopenEvo()
            poll("the notification to go") { mediaNotification() == null }

            // Leaving the page gives the controls up.
            load("/second", "Second page")
            assertNull(container.media.current.value)
        } finally {
            ui { container.updateSettings { it.copy(backgroundPlayback = false) } }
        }
    }

    @Test
    fun fullscreenVideoOffersPictureInPicture() {
        assumeTrue("No picture-in-picture here", activity.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE))
        load("/video", "Video")
        tapElement("play")
        waitFor("the video to fill the screen") { vm.fullscreen != null }
        waitFor("the picture-in-picture button") {
            compose.onAllNodesWithContentDescription("Picture in picture").fetchSemanticsNodes().isNotEmpty()
        }
        // As if both locks had been opened.
        ui {
            activity.appUnlocked = true
            activity.privateUnlocked = true
        }
        compose.onNodeWithContentDescription("Picture in picture").performClick()
        var unlockedBehindTheWindow = true
        val attempts = mutableListOf<String>()
        var checks = 0
        try {
            // Android flags the activity as soon as it asks. Wait until EVO is told the window has
            // arrived: asked back before that, EVO hears of neither change and the flag sticks.
            poll("picture-in-picture") { activity.inPictureInPicture }
            unlockedBehindTheWindow = activity.appUnlocked || activity.privateUnlocked
            Thread.sleep(1_000)

            // Without -W: on Android 8 it waits forever for a window that is already visible.
            poll("EVO to fill the screen again") {
                if (checks++ % 25 == 0) attempts += reopenEvo(waitUntilDrawn = false)
                !activity.inPictureInPicture
            }
        } catch (e: IllegalStateException) {
            recordPictureInPictureState(attempts)
            // Otherwise the small window stays up over the tests that follow.
            ui { activity.finishAndRemoveTask() }
            throw e
        }
        back()
        waitFor("fullscreen to close") { vm.fullscreen == null }
        assertFalse("EVO stayed unlocked behind the small window", unlockedBehindTheWindow)
    }

    /** A video playing in the page, not in full screen, has to fill the small window alone. */
    @Test
    fun aVideoInThePageMovesIntoTheSmallWindow() {
        assumeTrue("No picture-in-picture here", activity.hasPip)
        assumeTrue("This WebView can't report playback", container.engine.capabilities.mediaBridge)
        load("/film", "Film")
        tapElement("play")
        waitFor("the film to play") { vm.session.value?.state?.value?.media?.run { playing && isVideo && width == 320 } == true }
        compose.onNodeWithContentDescription("Picture in picture").assertIsDisplayed()
        screenshot("34-video-in-page")
        val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        try {
            // Going home is enough; Android 12 and later enter on their own.
            device.pressHome()
            poll("picture-in-picture") { activity.inPictureInPicture }
            poll("the film to fill the small window: ${film()}") { film() == "filled" }
            // The rule's clock drives the interface, and stands still between checks.
            poll("everything but the film to go") {
                compose.mainClock.advanceTimeBy(100)
                pageFillsTheWindow() &&
                    compose.onAllNodesWithContentDescription("Menu").fetchSemanticsNodes(atLeastOneRootRequired = false).isEmpty() &&
                    compose.onAllNodesWithContentDescription("Share").fetchSemanticsNodes(atLeastOneRootRequired = false).isEmpty()
            }
            Thread.sleep(1_000)
            capture("34-video-in-small-window")
            assertTrue("The film stopped", vm.session.value?.state?.value?.media?.playing == true)
            poll("EVO to fill the screen again") {
                reopenEvo(waitUntilDrawn = false)
                Thread.sleep(1_500)
                !activity.inPictureInPicture
            }
        } catch (e: IllegalStateException) {
            recordPictureInPictureState(emptyList())
            ui { activity.finishAndRemoveTask() }
            throw e
        }
        waitFor("the page to be as it was") { film() == "in the page" }
        compose.onNodeWithContentDescription("Address:", substring = true).assertIsDisplayed()
    }

    /** Whether the film covers the whole window. Doesn't wait for Compose, which rests while EVO is in the small window. */
    private fun film(): String {
        var result = ""
        onMainThread {
            vm.session.value?.evaluate(
                "(function(){var r=document.getElementById('clip').getBoundingClientRect();" +
                    "return r.left<=1&&r.top<=1&&r.right>=innerWidth-1&&r.bottom>=innerHeight-1?'filled':'in the page'})()",
            ) { result = it.orEmpty().trim('"') }
        }
        val deadline = SystemClock.uptimeMillis() + 5_000
        while (result.isEmpty() && SystemClock.uptimeMillis() < deadline) Thread.sleep(50)
        return result
    }

    private fun pageFillsTheWindow(): Boolean {
        var fills = false
        onMainThread {
            val window = activity.window.decorView
            fills = findWebView(window)?.let { it.width == window.width && it.height == window.height } == true
        }
        return fills
    }

    private fun capture(name: String) {
        val directory = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir") ?: return
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot() ?: return
        File(directory, "$name-api${Build.VERSION.SDK_INT}.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Parts written side by side, through Android's own Downloads folder, have to add up to the file. */
    @Test
    fun largeFilesComeOverSeveralConnections() {
        val name = "evo-large-${System.currentTimeMillis()}.bin"
        val request = DownloadRequest(server.url("/large.bin"), "EVO-test", null, "application/octet-stream", -1, null)
        ui { container.downloads.enqueue(request, name, private = false) }
        var most = 1
        waitFor("the download to finish", timeout = 90_000) {
            most = maxOf(most, container.downloads.progress.value.values.maxOfOrNull { it.connections } ?: 1)
            downloads().any { it.fileName == name && it.status == DownloadStatus.COMPLETED }
        }
        val record = downloads().first { it.fileName == name }
        val bytes = activity.contentResolver.openInputStream(record.targetUri!!.toUri())!!.use { it.readBytes() }
        assertTrue("The file is damaged: ${bytes.size} bytes", bytes.contentEquals(TestServer.LARGE))
        assertTrue("Only one request was made", server.requests.count { it == "/large.bin" } > 2)
        assertTrue("Several connections were never open at once", most > 1)
        ui { container.downloads.remove(record, deleteFile = true) }
    }

    /** Otherwise a private tab's video would still be up after leaving private tabs at their lock. */
    @Test
    fun leavingATabEndsItsFullscreenVideo() {
        load("/video", "Video")
        tapElement("play")
        waitFor("the video to fill the screen") { vm.fullscreen != null }
        openNewTab()
        waitFor("fullscreen to close") { vm.fullscreen == null }
    }

    /** As the launcher icon does. Any other intent would replace the one the activity started with. */
    private fun reopenEvo(waitUntilDrawn: Boolean = true): String {
        val start = SystemClock.uptimeMillis()
        val output = shell(
            "am start ${if (waitUntilDrawn) "-W " else ""}-a android.intent.action.MAIN -c android.intent.category.LAUNCHER " +
                "-n ${activity.packageName}/${MainActivity::class.java.name}",
        )
        return "am start took ${SystemClock.uptimeMillis() - start} ms: ${output.lines().filter { it.isNotBlank() }.joinToString("; ")}"
    }

    private fun shell(command: String): String =
        UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()).executeShellCommand(command)

    /** What Android says when picture-in-picture doesn't give way, for the CI log. */
    private fun recordPictureInPictureState(attempts: List<String>) {
        val directory = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir") ?: return
        val app = "Activity destroyed=${activity.isDestroyed}, EVO in picture-in-picture=${activity.inPictureInPicture}, " +
            "Android says ${activity.isInPictureInPictureMode}"
        // Creations, relaunches and windowing changes, as the system logged them.
        val events = shell("logcat -b events -d -v time").lines()
            .filter { "wm_" in it && "in.evorez.browser" in it }
        val tasks = shell("dumpsys activity activities").lines().map { it.trim() }
            .filter { line -> listOf("* Task{", "ResumedActivity").any { it in line } }
        val log = shell("logcat -d -v time -t 3000").lines()
            .filter { line -> listOf("PipTransition", "PipTaskOrganizer", "ANR in", "has died", "FATAL", "elaunch").any { it in line } }
        File(directory, "device-info-pip-api${Build.VERSION.SDK_INT}.txt").writeText(
            (listOf("Picture-in-picture didn't give way.", app) + attempts.take(3) + events.takeLast(25) + tasks.take(8) + log.takeLast(15))
                .joinToString("\n") { it.take(200) }
                .take(9_000) + "\n",
        )
    }

    private fun onMainThread(block: () -> Unit) = InstrumentationRegistry.getInstrumentation().runOnMainSync(block)

    private fun mediaNotification(): Notification? =
        activity.getSystemService(NotificationManager::class.java).activeNotifications
            .map { it.notification }
            .firstOrNull { it.channelId == EvoApplication.CHANNEL_MEDIA }

    private fun poll(what: String, condition: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + 30_000
        while (!condition()) {
            check(SystemClock.uptimeMillis() < deadline) { "Timed out waiting for $what" }
            Thread.sleep(200)
        }
    }

    /** For the record, not a pass or fail: how long a tab preview holds up the main thread. */
    @Test
    fun tabPreviewCaptureTime() {
        load("/article", "The quiet science of tides")
        waitForThumbnail()
        val times = List(5) {
            var micros = 0L
            ui {
                val start = SystemClock.elapsedRealtimeNanos()
                vm.captureThumbnail()
                micros = (SystemClock.elapsedRealtimeNanos() - start) / 1_000
            }
            Thread.sleep(200)
            micros
        }.sorted()
        val directory = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir") ?: return
        File(directory, "device-info-capture-api${Build.VERSION.SDK_INT}.txt")
            .writeText("Tab preview capture: median ${times[2] / 1000.0} ms, slowest ${times.last() / 1000.0} ms\n")
    }

    @Test
    fun readerViewShowsTheArticle() {
        load("/article", "The quiet science of tides")
        waitFor("the article to be detected") { vm.tabs.value.selectedId?.let { vm.readerAvailable[it] } == true }
        openMenu()
        tapIcon("Reader view")
        compose.onNodeWithContentDescription("Close reader").assertIsDisplayed()
        waitFor("the article") { compose.onAllNodesWithText("0%").fetchSemanticsNodes().isNotEmpty() }
        screenshot("09-reader")
        tapIcon("Close reader")
    }

    @Test
    fun bookmarkedPagesAreListed() {
        load("/home", "EVO test home")
        openMenu()
        tapIcon("Bookmark this page")
        waitFor("the bookmark") {
            compose.onAllNodesWithContentDescription("Remove bookmark").fetchSemanticsNodes().isNotEmpty()
        }
        tapIcon("Bookmarks")
        waitForText("EVO test home")
        screenshot("10-bookmarks")
    }

    @Test
    fun undoForClosedTabsIsWithdrawnOnceItCannotWork() {
        load("/home", "EVO test home")
        var offered: String? = null
        var afterNewTab: String? = null
        // In one block, so that the snackbar's own timeout can't clear it first.
        ui {
            vm.closeTab(vm.tabs.value.selectedId!!)
            offered = vm.message?.text
            vm.newTab()
            afterNewTab = vm.message?.text
        }
        assertEquals("Tab closed", offered)
        assertNull(afterNewTab)
    }

    @Test
    fun swipingACarouselCardAwayShowsTheNextOne() {
        ui { vm.closeAll(private = false) }
        load("/card-a", "Card A")
        val first = checkNotNull(vm.tabs.value.selectedId)
        openNewTab()
        load("/card-b", "Card B")
        ui { vm.select(first) }
        ui { container.updateSettings { it.copy(tabOverviewStyle = TabOverviewStyle.CAROUSEL) } }
        try {
            waitFor("the carousel setting") { container.settings.tabOverviewStyle == TabOverviewStyle.CAROUSEL }
            compose.onNodeWithContentDescription("Tabs:", substring = true).performClick()
            waitFor("the cards") {
                compose.onAllNodesWithContentDescription("Card A").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithContentDescription("Card A").performTouchInput { swipeUp() }
            waitFor("the card to close") { vm.tabs.value.tabs.none { it.title == "Card A" } }
            compose.waitForIdle()
            compose.onNodeWithContentDescription("Card B").assertIsDisplayed()
        } finally {
            ui { container.updateSettings { it.copy(tabOverviewStyle = TabOverviewStyle.GRID) } }
        }
    }

    @Test
    fun tabOverviewSwitchesBetweenTabs() {
        ui { vm.closeAll(private = false) }
        load("/home", "EVO test home")
        waitForThumbnail()
        openNewTab()
        load("/second", "Second page")
        waitForThumbnail()

        compose.onNodeWithContentDescription("Tabs:", substring = true).performClick()
        waitFor("the tab cards") {
            compose.onAllNodesWithContentDescription("EVO test home").fetchSemanticsNodes().isNotEmpty()
        }
        screenshot("11-tabs")
        compose.onAllNodesWithContentDescription("EVO test home").onFirst().performClick()
        waitFor("the first tab") { UrlDisplay.hostLabel(vm.tabs.value.selected?.url.orEmpty()).isNotEmpty() && pageTitle() == "EVO test home" }
    }
}
