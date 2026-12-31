package `in`.evorez.browser.engine

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.view.View
import kotlinx.coroutines.flow.StateFlow

/** Which store a session's WebView belongs to: the shared default, the ephemeral
 * private store, or a named user profile (its store name). */
sealed interface ProfileKind {
    data object Normal : ProfileKind
    data object Private : ProfileKind
    data class Named(val storeName: String) : ProfileKind
}

/** What the underlying engine can genuinely do on this device. */
data class EngineCapabilities(
    val privateProfiles: Boolean,
    val documentStartScripts: Boolean,
    val mediaBridge: Boolean,
    val algorithmicDarkening: Boolean,
    val safeBrowsing: Boolean,
    val enginePackage: String,
    val engineVersion: String,
)

/**
 * Google sign-in pages (accounts.google.*, accounts.youtube.com). These run inside
 * EVO like any page — the default user agent carries no WebView markers and no
 * X-Requested-With is sent — but the strict-mode third-party script/frame toggles
 * must never block them, or the sign-in button itself disappears.
 */
fun isGoogleSignInUrl(url: String): Boolean =
    url.startsWith("http", ignoreCase = true) && isGoogleSignInHost(Uri.parse(url).host)

private val GOOGLE_SIGN_IN_HOST = Regex("""^accounts\.google\.[a-z]{2,}(\.[a-z]{2})?$""")

/** Pure host check behind [isGoogleSignInUrl], split out so it is unit-testable without android.net.Uri. */
fun isGoogleSignInHost(host: String?): Boolean {
    val normalized = host?.lowercase() ?: return false
    return normalized == "accounts.youtube.com" || GOOGLE_SIGN_IN_HOST.matches(normalized)
}

enum class SecurityLevel { NONE, SECURE, INSECURE, DANGEROUS }

data class CertificateInfo(
    val issuedTo: String,
    val issuedBy: String,
    val validFrom: Long,
    val validUntil: Long,
)

enum class PageErrorKind { OFFLINE, DNS, CONNECTION, TIMEOUT, SSL, SAFE_BROWSING, BLOCKED, HTTPS_ONLY, CRASHED, UNSUPPORTED, GENERIC }

data class PageError(
    val kind: PageErrorKind,
    val url: String,
    val description: String = "",
    val certificate: CertificateInfo? = null,
)

data class MediaState(
    val playing: Boolean = false,
    val isVideo: Boolean = false,
    val width: Int = 0,
    val height: Int = 0,
    val muted: Boolean = false,
    val title: String = "",
    // EVO4-12: the media element's own rect in CSS layout coordinates
    // (getBoundingClientRect + scroll offsets), and the layout viewport
    // width it was measured against. Zero when unknown — picture-in-picture
    // then shows the whole page surface instead of a video crop.
    val rectLeft: Float = 0f,
    val rectTop: Float = 0f,
    val rectWidth: Float = 0f,
    val rectHeight: Float = 0f,
    val viewportWidth: Int = 0,
)

data class PageState(
    val url: String = "",
    val title: String = "",
    val progress: Int = 100,
    val loading: Boolean = false,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val security: SecurityLevel = SecurityLevel.NONE,
    val error: PageError? = null,
    /** ARGB colour advertised by the page, used for adaptive addressBar tint. */
    val themeColor: Int? = null,
    val readerAvailable: Boolean = false,
    val media: MediaState = MediaState(),
    val certificate: CertificateInfo? = null,
    /** From asking for the page until it finished loading; null until then. */
    val loadMillis: Long? = null,
)

data class FindResult(val active: Int = 0, val total: Int = 0, val done: Boolean = true)

data class HistoryItem(val url: String, val title: String, val offset: Int)

/** Per-session engine configuration derived from settings and site overrides. */
data class SessionConfig(
    val javaScript: Boolean = true,
    val thirdPartyCookies: Boolean = false,
    val desktopMode: Boolean = false,
    val userAgentOverride: String? = null,
    val textZoom: Int = 100,
    val forceZoom: Boolean = false,
    val darken: Boolean = false,
    val safeBrowsing: Boolean = true,
    /** Ask sites not to track, with the DNT and Sec-GPC headers on pages EVO opens. */
    val doNotTrack: Boolean = true,
    /** Frames per second to ask the system for while the page moves; null leaves it to the system. */
    val frameRate: Float? = null,
)

data class ResourceRequest(
    val url: String,
    val method: String,
    val isMainFrame: Boolean,
    val headers: Map<String, String>,
)

sealed interface InterceptDecision {
    data object Allow : InterceptDecision
    data object Block : InterceptDecision
}

data class ContextTarget(val linkUrl: String?, val imageUrl: String?, val text: String? = null)

/** A download the page asked for. blob: URLs can only be read by the page that created them. */
data class DownloadRequest(
    val url: String,
    val userAgent: String,
    val contentDisposition: String?,
    val mimeType: String?,
    val contentLength: Long,
    val referrer: String?,
)

enum class JsDialogType { ALERT, CONFIRM, PROMPT, BEFORE_UNLOAD }

class JsDialogRequest(
    val type: JsDialogType,
    val origin: String,
    val message: String,
    val defaultValue: String?,
    val confirm: (String?) -> Unit,
    val cancel: () -> Unit,
)

enum class WebPermission { CAMERA, MICROPHONE, PROTECTED_MEDIA, LOCATION }

class PermissionPrompt(
    val origin: String,
    val permissions: List<WebPermission>,
    val grant: (List<WebPermission>) -> Unit,
    val deny: () -> Unit,
)

class HttpAuthRequest(
    val host: String,
    val realm: String,
    val secure: Boolean,
    val proceed: (String, String) -> Unit,
    val cancel: () -> Unit,
)

class FileChooserRequest(
    val acceptTypes: List<String>,
    val multiple: Boolean,
    val capture: Boolean,
    val result: (Array<Uri>?) -> Unit,
)

/**
 * Host callbacks. All run on the main thread except [intercept], which the engine
 * calls on network threads and which must therefore be thread-safe.
 */
interface SessionDelegate {
    fun intercept(session: EngineSession, request: ResourceRequest): InterceptDecision = InterceptDecision.Allow

    /** A navigation initiated by page content. Return true to take it over. */
    fun onNavigationRequest(session: EngineSession, url: String, isMainFrame: Boolean, isRedirect: Boolean, hasGesture: Boolean): Boolean = false

    fun onPageStarted(session: EngineSession, url: String) {}
    fun onPageCommitted(session: EngineSession, url: String) {}
    fun onPageFinished(session: EngineSession, url: String) {}
    fun onVisited(session: EngineSession, url: String, isReload: Boolean) {}
    fun onTitle(session: EngineSession, url: String, title: String) {}

    /** Return true to veto the engine's default failure handling (HTTPS fallback). */
    fun onLoadFailed(session: EngineSession, error: PageError): Boolean = false

    /** Return a new, empty session to host a popup or target=_blank window, or null to block it. */
    fun onNewWindow(session: EngineSession, userGesture: Boolean): EngineSession? = null
    fun onCloseWindow(session: EngineSession) {}

    fun onFileChooser(session: EngineSession, request: FileChooserRequest): Boolean = false
    fun onPermissionRequest(session: EngineSession, prompt: PermissionPrompt) { prompt.deny() }
    fun onHttpAuth(session: EngineSession, request: HttpAuthRequest) { request.cancel() }
    fun onDownload(session: EngineSession, request: DownloadRequest) {}
    fun onEnterFullscreen(session: EngineSession, view: View, exit: () -> Unit) { exit() }
    fun onExitFullscreen(session: EngineSession) {}
    fun onJsDialog(session: EngineSession, dialog: JsDialogRequest) { dialog.cancel() }
    fun onContextMenu(session: EngineSession, target: ContextTarget) {}
    fun onRendererGone(session: EngineSession, crashed: Boolean) {}
    fun onScroll(session: EngineSession, scrollY: Int, delta: Int) {}
    /** Pull-down distance in pixels while overscrolled at the top; -1 means released. */
    fun onPull(session: EngineSession, distance: Float, released: Boolean) {}
    fun onMediaStateChanged(session: EngineSession, media: MediaState) {}
}

/** One tab's rendering surface. */
interface EngineSession {
    val profile: ProfileKind
    val view: View
    val state: StateFlow<PageState>
    val findResult: StateFlow<FindResult>
    var delegate: SessionDelegate

    fun load(url: String)
    fun reload()

    /**
     * Reload bypassing HTTP caches where the platform supports it — fresh
     * copies of the page and its resources, with cookies, storage and
     * saved passwords untouched. Its purpose is freshness, not speed.
     * Engines without a cache bypass fall back to a plain reload.
     */
    fun hardReload() = reload()

    fun stop()
    fun goBack()
    fun goForward()

    /**
     * Returns to the committed page when an error was reported without replacing it
     * (a rejected certificate, for example). False if there is nothing to reveal.
     */
    fun dismissError(): Boolean
    fun history(): List<HistoryItem>
    fun goToHistory(offset: Int)

    fun configure(config: SessionConfig)

    /**
     * Replaces the script in [slot] that runs before page scripts in every new document.
     * Slots are independent. False when this engine can't run scripts that early.
     */
    fun setDocumentStartScript(slot: String, script: String?): Boolean

    /**
     * Exposes [handler] to pages as window.[name]: a synchronous string-in,
     * string-out bridge for features pages drive directly (no-op by default).
     */
    fun setScriptBridge(name: String, handler: ((String) -> String)?) {}
    fun evaluate(script: String, callback: ((String?) -> Unit)? = null)

    fun find(query: String)
    fun findNext(forward: Boolean)
    fun clearFind()

    fun sendMediaCommand(command: String)

    fun saveState(): ByteArray?
    fun restoreState(state: ByteArray): Boolean

    fun captureThumbnail(maxWidthPx: Int): Bitmap?
    fun createPrintAdapter(jobName: String): android.print.PrintDocumentAdapter?
    fun saveArchive(path: String, callback: (Boolean) -> Unit)

    fun setActive(active: Boolean)
    fun attachTo(context: Context)
    fun destroy()
}

/** A script-free, storage-free view for documents EVO renders itself, such as reader view. */
interface DocumentView {
    val view: View

    /** Scroll progress from 0 to 1. */
    var onScroll: ((Float) -> Unit)?

    /** Called when the renderer process died. The view is already destroyed and unusable. */
    var onGone: (() -> Unit)?

    /** [baseUrl] resolves fragment links; the document itself is never fetched from it. */
    fun load(html: String, baseUrl: String)
    fun destroy()
}

interface BrowserEngine {
    val capabilities: EngineCapabilities

    /** Creates a session. PRIVATE requires [EngineCapabilities.privateProfiles]. */
    fun createSession(context: Context, profile: ProfileKind, config: SessionConfig, delegate: SessionDelegate): EngineSession

    /** Erases cookies, storage and cache belonging to the private profile. */
    fun endPrivateSession()

    fun clearBrowsingData(cookies: Boolean, cache: Boolean, storage: Boolean, context: Context, profile: ProfileKind = ProfileKind.Normal)
    fun defaultUserAgent(context: Context): String

    /** Reads the Cookie header for a URL from [profile]'s jar. Obtain on the main thread; call anywhere. */
    fun cookieSource(profile: ProfileKind): (String) -> String?
    /** Expires the cookies visible to [url] and deletes its origin's web storage. */
    fun clearSiteData(url: String, profile: ProfileKind = ProfileKind.Normal)

    /** Deletes a named profile's stored web data. False while it cannot be deleted yet. */
    fun deleteProfileStore(name: String): Boolean

    /** Loads made by the document go through [intercept]; tapped web links are handed to [onLink]. */
    fun createDocumentView(
        context: Context,
        profile: ProfileKind,
        intercept: (ResourceRequest) -> InterceptDecision,
        onLink: (String) -> Unit,
    ): DocumentView
    fun flush()
}
