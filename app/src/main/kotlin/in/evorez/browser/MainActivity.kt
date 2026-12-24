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
import `in`.evorez.browser.browser.UiMessage
import `in`.evorez.browser.engine.EngineSession
import `in`.evorez.browser.engine.FileChooserRequest
import `in`.evorez.browser.engine.MediaState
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

    /** The page on screen, whose video can move into the small window. */
    var pageOnScreen by mutableStateOf<EngineSession?>(null)

    /** The page showing nothing but its video, while that is in the small window. */
    private var videoPage: EngineSession? = null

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
            data?.data != null -> listOf(data.data!!)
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
        if (intent?.action != ACTION_SHOW_DOWNLOADS) return false
        requestedScreen = ACTION_SHOW_DOWNLOADS
        return true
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
        val background = playing && container.settings.backgroundPlayback && !isFinishing
        viewModel.onStop(background)
        if (background) MediaPlaybackService.start(this)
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
        if (!container.settings.autoPictureInPicture) return
        val session = videoSession ?: return
        if (session.state.value.media.leavesWithTheUser(fullscreen = viewModel.fullscreen != null)) enterPip()
    }

    /** Whether this device has the small window at all. */
    val hasPip: Boolean by lazy { packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE) }

    /** Whose video would move into the small window: the one in full screen, else the page on screen. */
    private val videoSession: EngineSession? get() = viewModel.fullscreen?.session ?: pageOnScreen

    fun enterPip() {
        if (!hasPip) return
        val media = videoSession?.state?.value?.media ?: return
        val entered = runCatching { enterPictureInPictureMode(pipParams(media.width, media.height, media.playing).build()) }
        if (entered.getOrDefault(false) != true) {
            viewModel.message = UiMessage("Allow picture-in-picture for EVO in Android's settings")
            return
        }
        // The small window is entered: pin the page zoom to 100 and stretch the
        // video to fill it. onPictureInPictureModeChanged(false) restores both.
        // A video already in full screen has the window to itself and needs none.
        if (viewModel.fullscreen == null) videoSession?.setVideoOnly(true)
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

    private data class PipVideo(val media: MediaState?, val fullscreen: Boolean, val autoEnter: Boolean)

    /**
     * Keeps the small window's shape and play button current, and lets Android 12+ slide a
     * playing video into it as the user goes home, whichever way the phone is held.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun keepPictureInPictureParamsCurrent() {
        if (!hasPip) return
        val enabled = container.settingsOrNull.filterNotNull().map { it.autoPictureInPicture }
        lifecycleScope.launch {
            snapshotFlow { videoSession to (viewModel.fullscreen != null) }
                .flatMapLatest { (session, fullscreen) -> (session?.state?.map { it.media } ?: flowOf(null)).map { it to fullscreen } }
                .combine(enabled) { (media, fullscreen), on ->
                    val video = media?.takeIf { it.isVideo }
                    PipVideo(video?.copy(title = ""), fullscreen, on && video?.leavesWithTheUser(fullscreen) == true)
                }
                .distinctUntilChanged()
                .collect {
                    video = it
                    updatePip()
                }
        }
        // Turning the phone moves the video, which is where the small window grows out of.
        window.decorView.addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
            if (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop) updatePip()
        }
    }

    private var video = PipVideo(null, fullscreen = false, autoEnter = false)

    private fun updatePip() {
        val media = video.media
        val params = pipParams(media?.width ?: 0, media?.height ?: 0, media?.playing == true)
        if (Build.VERSION.SDK_INT >= 31) params.setAutoEnterEnabled(video.autoEnter)
        // Only a full-screen video's place is known; the window's own size once it is small isn't it.
        if (media != null && video.fullscreen && !inPictureInPicture) videoBounds(media.width, media.height)?.let { params.setSourceRectHint(it) }
        runCatching { setPictureInPictureParams(params.build()) }
    }

    /** Muted videos are mostly decoration or adverts, and stay behind unless they fill the screen. */
    private fun MediaState.leavesWithTheUser(fullscreen: Boolean) = playing && isVideo && (fullscreen || !muted && width > 0 && height > 0)

    /** Play and pause inside the picture-in-picture window. */
    private fun playPauseAction(playing: Boolean): RemoteAction {
        val intent = PendingIntent.getBroadcast(this, 0, Intent(ACTION_PIP_TOGGLE).setPackage(packageName), PendingIntent.FLAG_IMMUTABLE)
        val icon = if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
        val title = if (playing) "Pause" else "Play"
        return RemoteAction(Icon.createWithResource(this, icon), title, title, intent)
    }

    private val pipToggle = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val session = videoPage ?: videoSession ?: return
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
        if (isInPictureInPictureMode) lock()
        videoPage?.setVideoOnly(false)
        // A video in full screen has the window to itself already; one in a page has to be given it.
        videoPage = if (isInPictureInPictureMode && viewModel.fullscreen == null) pageOnScreen else null
        videoPage?.setVideoOnly(true)
        // Entering or leaving the small window is when its shape matters most:
        // refresh it from the video's real dimensions (setAspectRatio in
        // pipParams), which the media bridge may only have just reported.
        updatePip()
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
        private const val ACTION_PIP_TOGGLE = "in.evorez.browser.PIP_TOGGLE"
        private const val PICKER_GRACE_MILLIS = 2 * 60_000L
        private val OUTSIDE_ACTIONS = setOf(Intent.ACTION_VIEW, Intent.ACTION_SEND, Intent.ACTION_WEB_SEARCH)
    }
}
