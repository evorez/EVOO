package `in`.evorez.browser

import android.Manifest
import android.app.Activity
import android.app.PictureInPictureParams
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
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
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import `in`.evorez.browser.browser.ActivityBridge
import `in`.evorez.browser.browser.BrowserViewModel
import `in`.evorez.browser.engine.FileChooserRequest
import `in`.evorez.browser.media.MediaPlaybackService
import `in`.evorez.browser.ui.EvoRoot
import java.io.File

class MainActivity : FragmentActivity(), ActivityBridge {
    private val viewModel: BrowserViewModel by viewModels()
    private val container get() = (application as EvoApplication).container

    var inPictureInPicture by mutableStateOf(false)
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
        request.result(uris.takeIf { it.isNotEmpty() }?.toTypedArray())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        viewModel.attach(this, this)
        // savedInstanceState is null for a new task, which is when "clear on exit" applies.
        viewModel.start(freshTask = savedInstanceState == null, intent = intent.takeIf { savedInstanceState == null })
        handleShortcutActions(intent)
        setContent { EvoRoot(viewModel, this) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (!handleShortcutActions(intent)) viewModel.handleIntent(intent)
    }

    var requestedScreen by mutableStateOf<String?>(null)

    private fun handleShortcutActions(intent: Intent?): Boolean {
        if (intent?.action != ACTION_SHOW_DOWNLOADS) return false
        requestedScreen = ACTION_SHOW_DOWNLOADS
        return true
    }

    override fun onStart() {
        super.onStart()
        MediaPlaybackService.stop(this)
        viewModel.onStart()
    }

    override fun onStop() {
        super.onStop()
        if (isChangingConfigurations) return
        // Returning from EVO's own file picker or camera doesn't need unlocking again.
        if (fileRequest == null) {
            appUnlocked = false
            privateUnlocked = false
        }
        val playing = container.media.current.value?.playing == true
        val background = playing && container.settings.backgroundPlayback && !isFinishing
        viewModel.onStop(background)
        if (background) MediaPlaybackService.start(this)
    }

    override fun onDestroy() {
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
        val fullscreen = viewModel.fullscreen ?: return
        if (!container.settings.autoPictureInPicture || !packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) return
        val media = fullscreen.session.state.value.media
        if (media.playing && media.isVideo) enterPip(media.width, media.height)
    }

    fun enterPip(width: Int, height: Int) {
        val ratio = if (width > 0 && height > 0) Rational(width, height) else Rational(16, 9)
        val clamped = when {
            ratio.toFloat() > 2.39f -> Rational(239, 100)
            ratio.toFloat() < 1 / 2.39f -> Rational(100, 239)
            else -> ratio
        }
        runCatching { enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(clamped).build()) }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPictureInPicture = isInPictureInPictureMode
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
    }
}
