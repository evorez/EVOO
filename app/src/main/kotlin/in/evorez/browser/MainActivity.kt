package `in`.evorez.browser

import android.Manifest
import android.app.Activity
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Rect
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Rational
import android.webkit.MimeTypeMap
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import `in`.evorez.browser.browser.ActivityBridge
import `in`.evorez.browser.browser.BrowserViewModel
import `in`.evorez.browser.engine.FileChooserRequest
import `in`.evorez.browser.media.MediaPlaybackService
import `in`.evorez.browser.privacy.UploadPolicy
import `in`.evorez.browser.ui.EvoRoot
import java.io.File
import javax.inject.Inject
import kotlin.math.min
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MainActivity : FragmentActivity(), ActivityBridge {
    private val viewModel: BrowserViewModel by viewModels()

    @Inject lateinit var container: AppContainer

    var inPictureInPicture by mutableStateOf(false)
        private set

    /** A link or search from another app brought the user here. */
    var openedFromOutside by mutableStateOf(false)
        private set

    // Both locks engage again after the app leaves the screen.
    var appUnlocked by mutableStateOf(false)
    var privateUnlocked by mutableStateOf(false)

    private var permissionCallback: ((Set<String>) -> Unit)? = null
    private var permissionsAsked: List<String> = emptyList()
    private val permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
        val granted = permissionsAsked.filterTo(HashSet()) { results[it] == true || holds(it) }
        permissionCallback?.invoke(granted)
        permissionCallback = null
    }

    private var fileRequest: FileChooserRequest? = null
    private var captureFile: File? = null
    private var pickingSince = 0L
    private val fileLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val request = fileRequest ?: return@registerForActivityResult
        fileRequest = null
        val data = result.data
        val clip = data?.clipData
        val uris: List<Uri> = when {
            result.resultCode != Activity.RESULT_OK -> emptyList()
            clip != null -> (0 until clip.itemCount).map { clip.getItemAt(it).uri }
            data?.data != null -> listOfNotNull(data?.data)
            else -> listOfNotNull(captureFile?.takeIf { it.length() > 0 }?.let(::shareUri))
        }
        request.result(uris.filter(::mayUpload).takeIf { it.isNotEmpty() }?.toTypedArray())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        viewModel.attach(this, this)
        // savedInstanceState is null for a new task, which is when "clear on exit" applies.
        viewModel.start(freshTask = savedInstanceState == null, intent = intent.takeIf { savedInstanceState == null })
        handleShortcutActions(intent)
        openedFromOutside = savedInstanceState == null && arrivesFromOutside(intent)
        setContent { EvoRoot(viewModel, this) }
        keepPictureInPictureParamsCurrent()
        ContextCompat.registerReceiver(this, pipToggle, IntentFilter(ACTION_PIP_TOGGLE), ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (arrivesFromOutside(intent)) openedFromOutside = true
        if (!handleShortcutActions(intent)) viewModel.handleIntent(intent)
    }

    private fun arrivesFromOutside(intent: Intent?) = intent != null && intent.action in OUTSIDE_ACTIONS &&
        intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0

    var requestedScreen by mutableStateOf<String?>(null)

    private fun handleShortcutActions(intent: Intent?): Boolean {
        return when (intent?.action) {
            ACTION_SHOW_DOWNLOADS -> {
                requestedScreen = ACTION_SHOW_DOWNLOADS
                true
            }
            ACTION_WIDGET_NEW_TAB -> {
                viewModel.newTab()
                true
            }
            ACTION_WIDGET_PRIVATE -> {
                viewModel.newTab(private = true)
                true
            }
            ACTION_WIDGET_SEARCH -> {
                viewModel.searchFocusRequested = true
                true
            }
            else -> false
        }
    }

    override fun onStart() {
        super.onStart()
        if (pickingSince != 0L && SystemClock.elapsedRealtime() - pickingSince > PICKER_GRACE_MILLIS) lock()
        pickingSince = 0L
        MediaPlaybackService.stop(this)
        viewModel.onStart()
    }

    override fun onStop() {
        super.onStop()
        if (isChangingConfigurations) return
        // Returning soon from EVO's own file picker or camera doesn't need unlocking again.
        if (fileRequest == null) lock() else pickingSince = SystemClock.elapsedRealtime()
        val playing = container.media.current.value?.playing == true
        // In picture-in-picture the video is still on screen, so a stop
        // there must keep it playing (no pause command, session stays
        // active) instead of treating it as backgrounded-off.
        // EVO2-12: a playing video that is eligible for auto-PiP counts the
        // same way — the pause command below was the app-controlled cause
        // of mobile PiP auto-pause whenever PiP entry lagged the stop.
        val pipMedia = viewModel.fullscreen?.session?.state?.value?.media
            ?: viewModel.session.value?.state?.value?.media
        val pipEligible = container.settings.autoPictureInPicture && pipMedia != null && pipMedia.isVideo && pipMedia.playing
        // Repair (Batch 2 device testing): pipEligible must not be gated on
        // MediaCenter's `current`, which can lag or miss the playing video
        // (muted/unpublished states) — when it missed, onStop(false) sent
        // pause + WebView.onPause to the very video sliding into PiP, which
        // is the mobile-UA YouTube auto-pause.
        val background = !isFinishing && pipEligible ||
            playing && !isFinishing && (isInPictureInPictureMode || container.settings.backgroundPlayback)
        // EVO2-18: saved passwords re-lock whenever EVO goes to the background.
        viewModel.lockPasswords()
        viewModel.onStop(background)
        if (background && !isInPictureInPictureMode) MediaPlaybackService.start(this)
    }

    private fun lock() {
        appUnlocked = false
        privateUnlocked = false
    }

    override fun onDestroy() {
        unregisterReceiver(pipToggle)
        fileRequest?.result(null)
        fileRequest = null
        viewModel.detach(this)
        super.onDestroy()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        @Suppress("DEPRECATION")
        if (level >= TRIM_MEMORY_RUNNING_LOW && level != TRIM_MEMORY_UI_HIDDEN) viewModel.onTrimMemory()
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        // Android 12+ enters on its own; see keepPictureInPictureParamsCurrent().
        if (Build.VERSION.SDK_INT >= 31) return
        if (!container.settings.autoPictureInPicture || !packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) return
        val media = viewModel.fullscreen?.session?.state?.value?.media
            ?: viewModel.session.value?.state?.value?.media
        if (media != null && media.playing && media.isVideo) enterPip(media.width, media.height)
    }

    fun enterPip(width: Int, height: Int) {
        val playing = viewModel.fullscreen?.session?.state?.value?.media?.playing
            ?: viewModel.session.value?.state?.value?.media?.playing == true
        // EVO4-12: stand our own media session down BEFORE the transition,
        // not after it (onPictureInPictureModeChanged is too late): two
        // active sessions race for focus and mobile players pause when
        // they lose it. Restored if the entry does not happen.
        container.media.suppressPublish = true
        val entered = runCatching { enterPictureInPictureMode(pipParams(width, height, playing).build()) }.getOrDefault(false)
        if (!entered) container.media.suppressPublish = false
    }

    private fun pipParams(width: Int, height: Int, playing: Boolean): PictureInPictureParams.Builder {
        val ratio = if (width > 0 && height > 0) Rational(width, height) else Rational(16, 9)
        val clamped = when {
            ratio.toFloat() > 2.39f -> Rational(239, 100)
            ratio.toFloat() < 1 / 2.39f -> Rational(100, 239)
            else -> ratio
        }
        return PictureInPictureParams.Builder().setAspectRatio(clamped).setActions(listOf(playPauseAction(playing)))
    }

    private data class PipVideo(val width: Int, val height: Int, val playing: Boolean, val autoEnter: Boolean)

    /**
     * Keeps picture-in-picture's shape and play button current, and lets Android 12+
     * slide a playing fullscreen video into it as the user goes home.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun keepPictureInPictureParamsCurrent() {
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) return
        val enabled = container.settingsOrNull.filterNotNull().map { it.autoPictureInPicture }
        lifecycleScope.launch {
            snapshotFlow { viewModel.fullscreen?.session to viewModel.session.value }
                .flatMapLatest { (fullscreenSession, currentSession) ->
                    (fullscreenSession ?: currentSession)?.state?.map { it.media } ?: flowOf(null)
                }
                .combine(enabled) { media, on ->
                    val video = media?.takeIf { it.isVideo }
                    // Batch 3: key auto-enter on the video's PRESENCE, not its
                    // playing flag. The flag can flicker during the PiP
                    // transition itself (a resize/pause event from the page),
                    // and flipping auto-enter off mid-transition cancels the
                    // entry — the activity then stops and the video pauses,
                    // which reads as "PiP auto-pauses" on mobile-UA pages.
                    // Android only auto-enters from fullscreen video, so a
                    // paused inline video never surprises anyone.
                    // EVO4-12: prefer the element rect's aspect — the picture
                    // the user sees — over the stream's intrinsic size.
                    val rectAspect = video?.takeIf { it.rectWidth > 0f && it.rectHeight > 0f }
                    PipVideo(
                        rectAspect?.rectWidth?.toInt() ?: video?.width ?: 0,
                        rectAspect?.rectHeight?.toInt() ?: video?.height ?: 0,
                        video?.playing == true,
                        on && video != null,
                    )
                }
                .distinctUntilChanged()
                .collect { video ->
                    val params = pipParams(video.width, video.height, video.playing)
                    if (Build.VERSION.SDK_INT >= 31) {
                        params.setAutoEnterEnabled(video.autoEnter)
                        if (video.autoEnter) videoBounds(video.width, video.height)?.let { params.setSourceRectHint(it) }
                    }
                    runCatching { setPictureInPictureParams(params.build()) }
                }
        }
    }

    /** Play and pause inside the picture-in-picture window. */
    private fun playPauseAction(playing: Boolean): RemoteAction {
        val intent = PendingIntent.getBroadcast(this, 0, Intent(ACTION_PIP_TOGGLE).setPackage(packageName), PendingIntent.FLAG_IMMUTABLE)
        val icon = if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
        val title = if (playing) "Pause" else "Play"
        return RemoteAction(Icon.createWithResource(this, icon), title, title, intent)
    }

    private val pipToggle = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val session = viewModel.fullscreen?.session ?: viewModel.session.value ?: return
            session.sendMediaCommand(if (session.state.value.media.playing) "pause" else "play")
        }
    }

    /** Where a fullscreen video sits once it is letterboxed into the window. */
    private fun videoBounds(width: Int, height: Int): Rect? {
        val view = window.decorView
        if (width <= 0 || height <= 0 || view.width == 0 || view.height == 0) return null
        val scale = min(view.width.toFloat() / width, view.height.toFloat() / height)
        val w = (width * scale).toInt()
        val h = (height * scale).toInt()
        val left = (view.width - w) / 2
        val top = (view.height - h) / 2
        return Rect(left, top, left + w, top + h)
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPictureInPicture = isInPictureInPictureMode
        // The small window floats over other apps without the activity ever stopping, so lock
        // now: expanding it back into EVO then asks to unlock.
        if (isInPictureInPictureMode) {
            // FIX-01: EVO's own media session stands down in PiP so the
            // page's session owns transport unchallenged (see MediaCenter).
            container.media.suppressPublish = true
            // Re-assert the (playing) session as active on PiP entry:
            // WebView resumed at important priority, so entry itself can
            // never pause the video (the reported auto-pause).
            viewModel.onStart()
            lock()
        } else {
            container.media.suppressPublish = false
        }
    }

    private fun holds(permission: String) = ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

    override fun requestPermissions(permissions: List<String>, result: (Set<String>) -> Unit) {
        val missing = permissions.filterNot(::holds)
        if (missing.isEmpty() || permissionCallback != null) {
            result(permissions.filterTo(HashSet(), ::holds))
            return
        }
        permissionsAsked = permissions
        permissionCallback = result
        permissionLauncher.launch(missing.toTypedArray())
    }

    override fun launch(intent: Intent): Boolean = try {
        startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }

    override fun chooseFiles(request: FileChooserRequest): Boolean {
        fileRequest?.result(null)
        fileRequest = request
        captureFile = null
        val types = request.acceptTypes.flatMap { it.split(',') }.map { it.trim() }.filter { it.isNotEmpty() }
            .map { if (it.startsWith(".")) MimeTypeMap.getSingleton().getMimeTypeFromExtension(it.drop(1).lowercase()) ?: "*/*" else it }
            .distinct()
        val wantsImage = types.isEmpty() || types.any { it.startsWith("image/") || it == "*/*" }
        if (request.capture && wantsImage) {
            requestPermissions(listOf(Manifest.permission.CAMERA)) { granted ->
                if (Manifest.permission.CAMERA in granted) launchChooser(captureIntent(), types, request.multiple, direct = true)
                else launchChooser(null, types, request.multiple, direct = false)
            }
        } else {
            launchChooser(captureIntent().takeIf { wantsImage && holds(Manifest.permission.CAMERA) }, types, request.multiple, direct = false)
        }
        return true
    }

    private fun mayUpload(uri: Uri): Boolean = UploadPolicy.allows(
        uri.scheme,
        uri.path?.let { runCatching { File(it).canonicalPath }.getOrNull() },
        listOf(dataDir.canonicalPath),
    )

    private fun captureIntent(): Intent {
        val directory = File(cacheDir, "shared").apply { mkdirs() }
        val file = File(directory, "capture-${System.currentTimeMillis()}.jpg")
        captureFile = file
        val uri = shareUri(file)
        return Intent(MediaStore.ACTION_IMAGE_CAPTURE)
            .putExtra(MediaStore.EXTRA_OUTPUT, uri)
            .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            .apply { clipData = ClipData.newRawUri("capture", uri) }
    }

    private fun shareUri(file: File): Uri = FileProvider.getUriForFile(this, "$packageName.files", file)

    private fun launchChooser(capture: Intent?, types: List<String>, multiple: Boolean, direct: Boolean) {
        val pick = Intent(Intent.ACTION_GET_CONTENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType(types.singleOrNull() ?: "*/*")
            .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, multiple)
        if (types.size > 1) pick.putExtra(Intent.EXTRA_MIME_TYPES, types.toTypedArray())
        val intent = if (direct && capture != null) capture else {
            Intent.createChooser(pick, "Choose file").apply {
                if (capture != null) putExtra(Intent.EXTRA_INITIAL_INTENTS, arrayOf(capture))
            }
        }
        try {
            fileLauncher.launch(intent)
        } catch (_: ActivityNotFoundException) {
            fileRequest?.result(null)
            fileRequest = null
        }
    }

    override fun ensureNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 && !holds(Manifest.permission.POST_NOTIFICATIONS)) {
            requestPermissions(listOf(Manifest.permission.POST_NOTIFICATIONS)) {}
        }
    }

    companion object {
        const val ACTION_SHOW_DOWNLOADS = "in.evorez.browser.SHOW_DOWNLOADS"
        const val ACTION_WIDGET_SEARCH = "in.evorez.browser.WIDGET_SEARCH"
        const val ACTION_WIDGET_NEW_TAB = "in.evorez.browser.WIDGET_NEW_TAB"
        const val ACTION_WIDGET_PRIVATE = "in.evorez.browser.WIDGET_PRIVATE"
        private const val ACTION_PIP_TOGGLE = "in.evorez.browser.PIP_TOGGLE"
        private const val PICKER_GRACE_MILLIS = 2 * 60_000L
        private val OUTSIDE_ACTIONS = setOf(Intent.ACTION_VIEW, Intent.ACTION_SEND, Intent.ACTION_WEB_SEARCH)
    }
}
