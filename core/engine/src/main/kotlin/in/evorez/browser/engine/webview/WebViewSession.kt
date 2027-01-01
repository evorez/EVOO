package `in`.evorez.browser.engine.webview

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.MutableContextWrapper
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.net.http.SslCertificate
import android.net.http.SslError
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.print.PrintDocumentAdapter
import android.view.ContextThemeWrapper
import android.view.Display
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.webkit.GeolocationPermissions
import android.webkit.HttpAuthHandler
import android.webkit.JsPromptResult
import android.webkit.JavascriptInterface
import android.webkit.JsResult
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.SafeBrowsingResponse
import android.webkit.SslErrorHandler
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.annotation.RequiresApi
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.ScriptHandler
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import `in`.evorez.browser.engine.CertificateInfo
import `in`.evorez.browser.engine.ContextTarget
import `in`.evorez.browser.engine.DownloadRequest
import `in`.evorez.browser.engine.EngineSession
import `in`.evorez.browser.engine.FileChooserRequest
import `in`.evorez.browser.engine.FindResult
import `in`.evorez.browser.engine.HistoryItem
import `in`.evorez.browser.engine.HttpAuthRequest
import `in`.evorez.browser.engine.InterceptDecision
import `in`.evorez.browser.engine.JsDialogRequest
import `in`.evorez.browser.engine.JsDialogType
import `in`.evorez.browser.engine.MediaState
import `in`.evorez.browser.engine.PageError
import `in`.evorez.browser.engine.PageErrorKind
import `in`.evorez.browser.engine.PageState
import `in`.evorez.browser.engine.PermissionPrompt
import `in`.evorez.browser.engine.ProfileKind
import `in`.evorez.browser.engine.ResourceRequest
import `in`.evorez.browser.engine.SecurityLevel
import `in`.evorez.browser.engine.SessionConfig
import `in`.evorez.browser.engine.SessionDelegate
import `in`.evorez.browser.engine.WebPermission
import `in`.evorez.browser.model.PROXY_UNREACHABLE_HEADER
import `in`.evorez.browser.model.hostOf
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import kotlin.math.min
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

@SuppressLint("SetJavaScriptEnabled")
internal class WebViewSession(
    private val engine: WebViewEngine,
    context: Context,
    override val profile: ProfileKind,
    private val config: SessionConfig,
    override var delegate: SessionDelegate,
) : EngineSession {
    private val contextWrapper = MutableContextWrapper(context)
    private val webView = EvoWebView(
        ContextThemeWrapper(
            contextWrapper,
            if (config.darken) android.R.style.Theme_Material_NoActionBar else android.R.style.Theme_Material_Light_NoActionBar,
        ),
        incognito = profile == ProfileKind.Private,
    )
    private val mutableState = MutableStateFlow(PageState())
    private val mutableFind = MutableStateFlow(FindResult())
    override val state: StateFlow<PageState> = mutableState.asStateFlow()
    override val findResult: StateFlow<FindResult> = mutableFind.asStateFlow()
    override val view: View get() = webView

    private val handler = Handler(Looper.getMainLooper())
    private val startScripts = HashMap<String, Pair<String, ScriptHandler>>()
    private var mediaReply: JavaScriptReplyProxy? = null
    private var desktopSite = false
    private var forceZoom = false
    private var preferredModeBaseline: Int? = null

    private var doNotTrack = false

    @Volatile
    private var pendingMainFrameUrl: String? = null

    /** When the page being loaded was asked for, on the elapsed-time clock; 0 when none is. */
    @Volatile
    private var requestedAt = 0L

    /** EVO's DNS proxy couldn't reach this main-frame page; shown once it finishes loading. */
    private var unreachable: PageError? = null
    private var destroyed = false

    init {
        try {
            initSession()
        } catch (t: Throwable) {
            // A WebView whose setup threw must not leak its native side.
            runCatching { webView.destroy() }
            throw t
        }
    }

    private fun initSession() {
        // The profile must be assigned before the WebView is used for anything else.
        when (profile) {
            ProfileKind.Private -> engine.bindPrivateProfile(webView)
            is ProfileKind.Named -> engine.bindNamedProfile(webView, profile.storeName)
            ProfileKind.Normal -> Unit
        }
        applyStaticSettings()
        configure(config)
        webView.webViewClient = Client()
        webView.webChromeClient = Chrome()
        webView.setDownloadListener { url, userAgent, disposition, mimeType, length ->
            // A navigation that becomes a download leaves the committed page on screen.
            val committed = webView.copyBackForwardList().currentItem
            val page = committed?.url.orEmpty()
            update {
                copy(url = page, title = committed?.title.orEmpty(), loading = false, progress = 100, security = securityFor(page))
            }
            update { copy(loading = false, progress = 100) }
            delegate.onDownload(this, DownloadRequest(url, userAgent, disposition, mimeType, length, page.ifEmpty { null }))
        }
        webView.setFindListener { ordinal, count, done ->
            mutableFind.value = FindResult(if (count == 0) 0 else ordinal + 1, count, done)
        }
        webView.setOnLongClickListener { handleLongPress() }
        webView.scrollListener = { y, delta -> delegate.onScroll(this, y, delta) }
        webView.pullListener = { distance, released -> delegate.onPull(this, distance, released) }
        installMediaBridge()
    }

    // REQUESTED_WITH_HEADER_ALLOW_LIST is restricted API in androidx.webkit, but it is guarded by a runtime
    // feature check and is the only way to stop WebView sending the app's package name to every website.
    @SuppressLint("RestrictedApi")
    private fun applyStaticSettings() {
        webView.settings.apply {
            domStorageEnabled = true
            setSupportMultipleWindows(true)
            javaScriptCanOpenWindowsAutomatically = false
            allowFileAccess = false
            allowContentAccess = false
            allowFileAccessFromFileURLs = false
            allowUniversalAccessFromFileURLs = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            builtInZoomControls = true
            displayZoomControls = false
            useWideViewPort = true
            loadWithOverviewMode = true
            mediaPlaybackRequiresUserGesture = true
        }
        // No edge glow: pull-to-refresh and the collapsing bar do the talking.
        webView.overScrollMode = View.OVER_SCROLL_NEVER
        // Passkeys (EVO2-18): let pages run WebAuthn ceremonies through
        // Credential Manager where the platform WebView exposes the feature.
        // FOR_BROWSER covers arbitrary sites (a full browser, not a
        // first-party app); where the platform refuses it for a
        // non-privileged app the setting simply stays off, exactly as today.
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_AUTHENTICATION)) {
            runCatching {
                WebSettingsCompat.setWebAuthenticationSupport(
                    webView.settings,
                    WebSettingsCompat.WEB_AUTHENTICATION_SUPPORT_FOR_BROWSER,
                )
            }
        }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST)) {
            // An empty allow list: send X-Requested-With to no origin.
            WebSettingsCompat.setRequestedWithHeaderOriginAllowList(webView.settings, emptySet())
        }
    }

    override fun configure(config: SessionConfig) {
        val settings = webView.settings
        settings.javaScriptEnabled = config.javaScript
        settings.textZoom = config.textZoom
        settings.safeBrowsingEnabled = config.safeBrowsing
        val userAgent = config.userAgentOverride
            ?: if (config.desktopMode) UserAgents.desktop(engine.baseUserAgent) else UserAgents.mobile(engine.baseUserAgent)
        if (settings.userAgentString != userAgent) settings.userAgentString = userAgent
        engine.cookieManager(profile).setAcceptThirdPartyCookies(webView, config.thirdPartyCookies)
        if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
            WebSettingsCompat.setAlgorithmicDarkeningAllowed(settings, config.darken)
        }
        forceZoom = config.forceZoom
        desktopSite = config.desktopMode
        doNotTrack = config.doNotTrack
        if (Build.VERSION.SDK_INT >= 35) {
            webView.requestedFrameRate = config.frameRate ?: View.REQUESTED_FRAME_RATE_CATEGORY_DEFAULT
        } else {
            applyPreferredDisplayMode(config.frameRate)
        }
    }

    override fun load(url: String) {
        pendingMainFrameUrl = url
        requestedAt = SystemClock.elapsedRealtime()
        update { copy(url = url, error = null, loading = true, progress = 5, security = securityFor(url), loadMillis = null) }
        if (doNotTrack) webView.loadUrl(url, PRIVACY_HEADERS) else webView.loadUrl(url)
    }

    override fun reload() {
        val error = mutableState.value.error
        // Show progress from the tap, not from the first response (FIX-13):
        // reload is a load like any other, starting right now.
        update { copy(error = null, loading = true) }
        requestedAt = SystemClock.elapsedRealtime()
        if (error != null && error.url.isNotEmpty() && error.url != webView.url) load(error.url) else webView.reload()
    }

    override fun hardReload() {
        val error = mutableState.value.error
        update { copy(error = null, loading = true) }
        requestedAt = SystemClock.elapsedRealtime()
        // Drop the HTTP cache (never cookies, storage or passwords), then
        // reload exactly as a normal reload would — the engine keeps its
        // own POST/resubmission handling; nothing is resubmitted by us.
        webView.clearCache(false)
        if (error != null && error.url.isNotEmpty() && error.url != webView.url) load(error.url) else webView.reload()
    }

    override fun stop() {
        webView.stopLoading()
        requestedAt = 0
        update { copy(loading = false, progress = 100) }
    }

    override fun goBack() {
        if (webView.canGoBack()) {
            update { copy(error = null) }
            requestedAt = SystemClock.elapsedRealtime()
            webView.goBack()
        }
    }

    override fun goForward() {
        if (webView.canGoForward()) {
            update { copy(error = null) }
            requestedAt = SystemClock.elapsedRealtime()
            webView.goForward()
        }
    }

    override fun dismissError(): Boolean {
        val error = mutableState.value.error ?: return false
        val committed = webView.url ?: return false
        if (error.kind == PageErrorKind.CRASHED || sameDocument(committed, error.url)) return false
        update { copy(error = null, url = committed, security = securityFor(committed), loading = false, progress = 100) }
        return true
    }

    override fun history(): List<HistoryItem> {
        val list = webView.copyBackForwardList()
        return (0 until list.size).map { index ->
            val item = list.getItemAtIndex(index)
            HistoryItem(item.url, item.title.orEmpty(), index - list.currentIndex)
        }.filter { it.offset != 0 }
    }

    override fun goToHistory(offset: Int) {
        if (webView.canGoBackOrForward(offset)) {
            update { copy(error = null) }
            requestedAt = SystemClock.elapsedRealtime()
            webView.goBackOrForward(offset)
        }
    }

    override fun setDocumentStartScript(slot: String, script: String?): Boolean {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) return false
        val wanted = script?.takeIf { it.isNotEmpty() }
        val current = startScripts[slot]
        if (current?.first == wanted) return true
        current?.second?.remove()
        if (wanted == null) startScripts.remove(slot)
        else startScripts[slot] = wanted to WebViewCompat.addDocumentStartJavaScript(webView, wanted, setOf("*"))
        return true
    }

    // One bridge instance per name: wallet, passwords and the shield
    // fetch guard coexist on a session. (Previously a single shared
    // handler meant the last install silently answered for every name.)
    private val scriptBridges = HashMap<String, Any>()

    override fun setScriptBridge(name: String, handler: ((String) -> String)?) {
        synchronized(scriptBridges) {
            if (handler == null) {
                scriptBridges.remove(name)
                webView.removeJavascriptInterface(name)
                return
            }
            val bridge = object {
                @JavascriptInterface
                fun post(message: String): String =
                    runCatching { handler(message) }.getOrNull().orEmpty()
            }
            scriptBridges[name] = bridge
            webView.addJavascriptInterface(bridge, name)
        }
    }

    override fun evaluate(script: String, callback: ((String?) -> Unit)?) {
        if (destroyed) return
        webView.evaluateJavascript(script, callback?.let { cb -> ValueCallback { cb(it) } })
    }

    override fun find(query: String) {
        if (query.isEmpty()) clearFind() else webView.findAllAsync(query)
    }

    override fun findNext(forward: Boolean) = webView.findNext(forward)

    override fun clearFind() {
        webView.clearMatches()
        mutableFind.value = FindResult()
    }

    // mediaReply only exists when WEB_MESSAGE_LISTENER is supported.
    @SuppressLint("RequiresFeature")
    override fun sendMediaCommand(command: String) {
        mediaReply?.postMessage(command)
    }

    override fun saveState(): ByteArray? = runCatching {
        // A detached or crashed-renderer WebView may refuse to save; that must never
        // take down the tab switch that asked (restoreState is guarded the same way).
        val bundle = Bundle()
        webView.saveState(bundle) ?: return@runCatching null
        val entries = bundle.keySet().mapNotNull { key -> bundle.getByteArray(key)?.let { key to it } }
        if (entries.isEmpty()) return@runCatching null
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.writeInt(entries.size)
            entries.forEach { (key, value) ->
                out.writeUTF(key)
                out.writeInt(value.size)
                out.write(value)
            }
        }
        bytes.toByteArray()
    }.getOrNull()

    override fun restoreState(state: ByteArray): Boolean = runCatching {
        val bundle = Bundle()
        DataInputStream(ByteArrayInputStream(state)).use { input ->
            val count = input.readInt()
            require(count in 0..MAX_STATE_ENTRIES) { "Too many tab-state entries" }
            repeat(count) {
                val key = input.readUTF()
                val size = input.readInt()
                require(size in 0..MAX_STATE_ENTRY_BYTES) { "Tab-state entry too large" }
                val value = ByteArray(size)
                input.readFully(value)
                bundle.putByteArray(key, value)
            }
        }
        webView.restoreState(bundle) != null
    }.getOrDefault(false)

    override fun captureThumbnail(maxWidthPx: Int): Bitmap? {
        // From the tabs screen the page view is out of the window; drawing it then is
        // not supported everywhere. Its thumbnail was taken when the screen opened.
        if (!webView.isAttachedToWindow) return null
        val width = webView.width
        val height = webView.height
        if (width <= 0 || height <= 0 || mutableState.value.error != null) return null
        val scale = min(1f, maxWidthPx.toFloat() / width)
        val bitmapWidth = (width * scale).toInt().coerceAtLeast(1)
        val bitmapHeight = min(height * scale, bitmapWidth * 1.45f).toInt().coerceAtLeast(1)
        return runCatching {
            val bitmap = Bitmap.createBitmap(bitmapWidth, bitmapHeight, Bitmap.Config.RGB_565)
            val canvas = Canvas(bitmap)
            canvas.scale(scale, scale)
            canvas.translate(-webView.scrollX.toFloat(), -webView.scrollY.toFloat())
            webView.draw(canvas)
            bitmap
        }.getOrNull()
    }

    override fun createPrintAdapter(jobName: String): PrintDocumentAdapter = webView.createPrintDocumentAdapter(jobName)

    override fun saveArchive(path: String, callback: (Boolean) -> Unit) {
        webView.saveWebArchive(path, false) { saved -> callback(saved != null) }
    }

    override fun setActive(active: Boolean) {
        if (destroyed) return
        if (active) {
            webView.onResume()
            webView.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
        } else {
            webView.onPause()
            webView.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_BOUND, true)
        }
    }

    override fun attachTo(context: Context) {
        contextWrapper.baseContext = context
    }

    /**
     * Batch 3: per-window frame-rate requests need Android 15
     * (requestedFrameRate); on API 26-34 the rate setting silently did
     * nothing. WindowManager.LayoutParams.preferredDisplayModeId
     * (API 23+) covers the whole gap through the same preferred-mode
     * mechanism the Window convenience setter used. The closest supported
     * mode at or below the requested rate is chosen among the current
     * display's modes at its current resolution; below the panel's top
     * rate that is an exact match, above it the platform keeps the panel
     * as-is. The previous mode id is remembered and restored when the
     * session destroys. (Neither Display.requestPreferredDisplayModeId
     * nor Window.setPreferredDisplayModeId is in the compileSdk 37 stubs
     * — verified against the current references and the compiler; two
     * earlier drafts assumed one or the other.)
     */
    private fun applyPreferredDisplayMode(targetFps: Float?) {
        if (targetFps == null) {
            restorePreferredDisplayMode()
            return
        }
        // Context.getDisplay() is API 30+; below that the default display
        // comes from the WindowManager (deprecated there, still correct).
        @Suppress("DEPRECATION")
        val display = if (Build.VERSION.SDK_INT >= 30) {
            webView.context.display
        } else {
            (webView.context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager)?.defaultDisplay
        } ?: return
        val best = display.supportedModes
            .filter { it.physicalWidth == display.mode.physicalWidth && it.physicalHeight == display.mode.physicalHeight }
            .maxByOrNull { it.refreshRate.takeIf { fps -> fps <= targetFps + 0.5f } ?: Float.MIN_VALUE }
            ?: return
        if (best.modeId == display.mode.modeId) return
        val window = activityWindow() ?: return
        val attrs = window.attributes
        if (preferredModeBaseline == null) preferredModeBaseline = attrs.preferredDisplayModeId
        attrs.preferredDisplayModeId = best.modeId
        runCatching { window.attributes = attrs }
    }

    private fun restorePreferredDisplayMode() {
        val baseline = preferredModeBaseline ?: return
        preferredModeBaseline = null
        val window = activityWindow() ?: return
        val attrs = window.attributes
        attrs.preferredDisplayModeId = baseline
        runCatching { window.attributes = attrs }
    }

    /** The host activity's window, unwrapping themed/context-wrapper chains. */
    private fun activityWindow(): Window? {
        var ctx: Context? = webView.context
        while (ctx != null) {
            if (ctx is Activity) return ctx.window
            ctx = (ctx as? ContextWrapper)?.baseContext
        }
        return null
    }

    override fun destroy() {
        if (destroyed) return
        destroyed = true
        if (Build.VERSION.SDK_INT < 35) restorePreferredDisplayMode()
        handler.removeCallbacksAndMessages(null)
        (webView.parent as? ViewGroup)?.removeView(webView)
        webView.scrollListener = null
        webView.pullListener = null
        webView.stopLoading()
        webView.webChromeClient = null
        webView.webViewClient = DetachedClient()
        webView.setDownloadListener(null)
        if (profile == ProfileKind.Private) {
            webView.clearCache(true)
            webView.clearFormData()
            webView.clearHistory()
            webView.clearSslPreferences()
        }
        webView.destroy()
    }

    // WebView doesn't always call onReceivedTitle for back and forward navigations.
    private fun syncTitle(view: WebView, url: String) {
        val title = view.title.orEmpty()
        if (title.isEmpty() || title == mutableState.value.title) return
        update { copy(title = title) }
        delegate.onTitle(this, url, title)
    }

    private inline fun update(transform: PageState.() -> PageState) {
        mutableState.value = mutableState.value.transform()
    }

    private fun refreshNavigation() = update { copy(canGoBack = webView.canGoBack(), canGoForward = webView.canGoForward()) }

    private fun originOf(url: String?): String? {
        val uri = url?.let { runCatching { Uri.parse(it) }.getOrNull() } ?: return null
        val host = uri.host ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        return if (uri.port > 0) "$scheme://$host:${uri.port}" else "$scheme://$host"
    }

    private fun securityFor(url: String): SecurityLevel = when {
        url.startsWith("https:", true) -> SecurityLevel.SECURE
        url.startsWith("http:", true) -> SecurityLevel.INSECURE
        else -> SecurityLevel.NONE
    }

    private fun SslCertificate.toInfo() = CertificateInfo(
        issuedTo = issuedTo?.cName?.ifEmpty { issuedTo?.dName }.orEmpty(),
        issuedBy = issuedBy?.oName?.ifEmpty { issuedBy?.cName }.orEmpty(),
        validFrom = validNotBeforeDate?.time ?: 0,
        validUntil = validNotAfterDate?.time ?: 0,
    )

    private fun fail(error: PageError) {
        if (delegate.onLoadFailed(this, error)) return
        update {
            copy(
                error = error,
                title = "",
                loading = false,
                progress = 100,
                url = error.url,
                security = if (error.kind == PageErrorKind.SSL || error.kind == PageErrorKind.SAFE_BROWSING) SecurityLevel.DANGEROUS else security,
            )
        }
        delegate.onTitle(this, error.url, "")
    }

    private fun queryThemeColor() {
        if (!webView.settings.javaScriptEnabled) return
        evaluate(Scripts.THEME_COLOR) { raw -> update { copy(themeColor = CssColor.parse(raw)) } }
    }

    /** A desktop-site request also lays out responsive pages wide, not at the phone's width. */
    private fun applyDesktopViewport() {
        if (!desktopSite) return
        evaluate(
            "(function(){var h=document.head;if(!h)return;var m=document.querySelector('meta[name=viewport]');" +
                "if(!m){m=document.createElement('meta');m.name='viewport';h.appendChild(m);}" +
                "m.setAttribute('content','width=1024');})()",
        )
    }

    private fun applyForceZoom() {
        if (!forceZoom) return
        evaluate(
            "(function(){var m=document.querySelector('meta[name=viewport]');if(m){m.setAttribute('content'," +
                "m.getAttribute('content').replace(/user-scalable\\s*=\\s*(no|0)/i,'user-scalable=yes')" +
                ".replace(/maximum-scale\\s*=\\s*[\\d.]+/i,'maximum-scale=10'));}})()",
        )
    }

    private fun installMediaBridge() {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) return
        WebViewCompat.addWebMessageListener(webView, Scripts.MEDIA_BRIDGE, setOf("*")) { _, message, sourceOrigin, isMainFrame, replyProxy ->
            // Only the committed main frame may drive the media controls; a framed ad must not fake them.
            if (!isMainFrame) return@addWebMessageListener
            val origin = originOf(webView.url) ?: return@addWebMessageListener
            if (originOf(sourceOrigin.toString()) != origin) return@addWebMessageListener
            val data = message.data ?: return@addWebMessageListener
            if (data.length > 2_000) return@addWebMessageListener
            val json = runCatching { JSONObject(data) }.getOrNull() ?: return@addWebMessageListener
            val rect = json.optJSONArray("rect")
            fun rectPart(index: Int): Float =
                rect?.optDouble(index)?.toFloat()?.takeIf { it.isFinite() }?.coerceIn(-100_000f, 100_000f) ?: 0f
            val media = MediaState(
                playing = json.optBoolean("playing"),
                isVideo = json.optBoolean("video"),
                width = json.optInt("width").coerceIn(0, 16_384),
                height = json.optInt("height").coerceIn(0, 16_384),
                muted = json.optBoolean("muted"),
                title = json.optString("title").take(200).ifEmpty { mutableState.value.title },
                rectLeft = rectPart(0),
                rectTop = rectPart(1),
                rectWidth = rectPart(2).coerceAtLeast(0f),
                rectHeight = rectPart(3).coerceAtLeast(0f),
                viewportWidth = json.optInt("vw").coerceIn(0, 16_384),
            )
            mediaReply = replyProxy
            update { copy(media = media) }
            delegate.onMediaStateChanged(this, media)
        }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addDocumentStartJavaScript(webView, Scripts.mediaHooks, setOf("*"))
        }
    }

    private fun handleLongPress(): Boolean {
        val hit = webView.hitTestResult
        val extra = hit.extra
        return when (hit.type) {
            WebView.HitTestResult.SRC_ANCHOR_TYPE -> {
                delegate.onContextMenu(this, ContextTarget(extra, null))
                true
            }
            WebView.HitTestResult.IMAGE_TYPE -> {
                delegate.onContextMenu(this, ContextTarget(null, extra))
                true
            }
            WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE -> {
                val message = Handler(Looper.getMainLooper()) { msg ->
                    val link = msg.data.getString("url")
                    delegate.onContextMenu(this, ContextTarget(link, extra, msg.data.getString("title")))
                    true
                }.obtainMessage()
                webView.requestFocusNodeHref(message)
                true
            }
            else -> false
        }
    }

    /** Stands in while a session is torn down, so a dying renderer can't take the app with it. */
    private class DetachedClient : WebViewClient() {
        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail) = true
    }

    private inner class Client : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val url = request.url.toString()
            val handled = delegate.onNavigationRequest(this@WebViewSession, url, request.isForMainFrame, request.isRedirect, request.hasGesture())
            if (!handled && request.isForMainFrame) {
                pendingMainFrameUrl = url
                if (!request.isRedirect || requestedAt == 0L) requestedAt = SystemClock.elapsedRealtime()
            }
            return handled
        }

        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
            val info = ResourceRequest(
                url = request.url.toString(),
                method = request.method ?: "GET",
                isMainFrame = request.isForMainFrame,
                headers = request.requestHeaders ?: emptyMap(),
            )
            if (info.isMainFrame) {
                pendingMainFrameUrl = info.url
                // Form posts and scripted navigations are only seen here.
                if (requestedAt == 0L) requestedAt = SystemClock.elapsedRealtime()
            }
            return when (delegate.intercept(this@WebViewSession, info)) {
                InterceptDecision.Allow -> null
                InterceptDecision.Block -> WebViewEngine.blockedResponseFor(info)
            }
        }

        override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
            mediaReply = null
            if (unreachable?.let { sameDocument(it.url, url) } == false) unreachable = null
            if (requestedAt == 0L) requestedAt = SystemClock.elapsedRealtime()
            update {
                copy(
                    url = url, loading = true, progress = 5, error = null, themeColor = null,
                    media = MediaState(), security = securityFor(url), certificate = null, loadMillis = null,
                )
            }
            delegate.onPageStarted(this@WebViewSession, url)
        }

        override fun onPageCommitVisible(view: WebView, url: String) {
            refreshNavigation()
            update { copy(certificate = view.certificate?.toInfo(), security = securityFor(url)) }
            delegate.onPageCommitted(this@WebViewSession, url)
            queryThemeColor()
            applyDesktopViewport()
            applyForceZoom()
        }

        override fun onPageFinished(view: WebView, url: String) {
            refreshNavigation()
            val took = requestedAt.takeIf { it != 0L }?.let { SystemClock.elapsedRealtime() - it }
            requestedAt = 0
            unreachable?.takeIf { sameDocument(it.url, url) }?.let {
                unreachable = null
                fail(it)
            }
            if (mutableState.value.error == null) {
                val current = view.url ?: url
                update { copy(loadMillis = took ?: loadMillis) }
                update { copy(loading = false, progress = 100, url = current, certificate = view.certificate?.toInfo(), security = securityFor(current)) }
                syncTitle(view, current)
                delegate.onPageFinished(this@WebViewSession, current)
                queryThemeColor()
                applyDesktopViewport()
                applyForceZoom()
                if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) evaluate(Scripts.mediaHooks)
            } else {
                update { copy(loading = false, progress = 100) }
            }
        }

        override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
            refreshNavigation()
            if (mutableState.value.error == null) update { copy(url = url, security = securityFor(url)) }
            delegate.onVisited(this@WebViewSession, url, isReload)
        }

        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (!request.isForMainFrame) return
            val description = error.description?.toString().orEmpty()
            if (description.contains("ERR_ABORTED")) return
            val url = request.url.toString()
            // A rejected certificate is reported twice; keep the more specific SSL error.
            val existing = mutableState.value.error
            if (existing?.kind == PageErrorKind.SSL && existing.url == url) return
            fail(PageError(errorKind(error.errorCode, description), url, description))
        }

        override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, errorResponse: WebResourceResponse) {
            // A plain HTTP page that EVO's DNS proxy couldn't reach: show EVO's error page,
            // not the proxy's. (HTTPS failures arrive in onReceivedError.)
            if (!request.isForMainFrame || errorResponse.statusCode != 502) return
            val marked = errorResponse.responseHeaders.orEmpty().keys.any { it.equals(PROXY_UNREACHABLE_HEADER, ignoreCase = true) }
            if (marked) unreachable = PageError(PageErrorKind.CONNECTION, request.url.toString(), "The site couldn't be reached")
        }

        override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
            // Certificate validation is never bypassed.
            handler.cancel()
            val failing = error.url ?: return
            val pending = pendingMainFrameUrl
            val isMainFrame = pending == null || sameDocument(failing, pending) || view.url?.let { sameDocument(failing, it) } == true
            if (isMainFrame) {
                fail(PageError(PageErrorKind.SSL, failing, sslReason(error), error.certificate?.toInfo()))
            }
        }

        override fun onReceivedHttpAuthRequest(view: WebView, handler: HttpAuthHandler, host: String, realm: String) {
            engine.proxyCredentials?.invoke(host, realm)?.let { (user, password) ->
                handler.proceed(user, password)
                return
            }
            val secure = view.url?.startsWith("https:") == true
            delegate.onHttpAuth(
                this@WebViewSession,
                HttpAuthRequest(host, realm, secure, { user, password -> handler.proceed(user, password) }, handler::cancel),
            )
        }

        @RequiresApi(27)
        override fun onSafeBrowsingHit(view: WebView, request: WebResourceRequest, threatType: Int, callback: SafeBrowsingResponse) {
            callback.backToSafety(false)
            if (request.isForMainFrame) fail(PageError(PageErrorKind.SAFE_BROWSING, request.url.toString(), "Google Safe Browsing flagged this site"))
        }

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            val crashed = detail.didCrash()
            val url = mutableState.value.url
            update { copy(loading = false, error = PageError(PageErrorKind.CRASHED, url, if (crashed) "The page renderer crashed" else "The page was closed to free memory")) }
            destroy()
            delegate.onRendererGone(this@WebViewSession, crashed)
            return true
        }
    }

    private inner class Chrome : WebChromeClient() {
        override fun onProgressChanged(view: WebView, newProgress: Int) {
            update { copy(progress = newProgress.coerceIn(0, 100)) }
        }

        override fun onReceivedTitle(view: WebView, title: String?) {
            // The engine's own error page reports a title too ("Webpage not available").
            if (mutableState.value.error != null) return
            val text = title.orEmpty()
            update { copy(title = text) }
            delegate.onTitle(this@WebViewSession, view.url ?: mutableState.value.url, text)
        }

        override fun onShowCustomView(view: View, callback: CustomViewCallback) {
            delegate.onEnterFullscreen(this@WebViewSession, view) { callback.onCustomViewHidden() }
        }

        override fun onHideCustomView() {
            delegate.onExitFullscreen(this@WebViewSession)
        }

        override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: android.os.Message): Boolean {
            val child = delegate.onNewWindow(this@WebViewSession, isUserGesture) as? WebViewSession ?: return false
            val transport = resultMsg.obj as? WebView.WebViewTransport ?: return false
            transport.webView = child.webView
            resultMsg.sendToTarget()
            return true
        }

        override fun onCloseWindow(window: WebView) {
            delegate.onCloseWindow(this@WebViewSession)
        }

        override fun onShowFileChooser(webView: WebView, filePathCallback: ValueCallback<Array<android.net.Uri>>, fileChooserParams: FileChooserParams): Boolean {
            val types = fileChooserParams.acceptTypes.orEmpty()
                .flatMap { it.split(',') }.map { it.trim() }.filter { it.isNotEmpty() }
            val request = FileChooserRequest(
                acceptTypes = types,
                multiple = fileChooserParams.mode == FileChooserParams.MODE_OPEN_MULTIPLE,
                capture = fileChooserParams.isCaptureEnabled,
                result = { filePathCallback.onReceiveValue(it) },
            )
            return delegate.onFileChooser(this@WebViewSession, request)
        }

        override fun onPermissionRequest(request: PermissionRequest) {
            val wanted = request.resources.mapNotNull(::permissionFor)
            if (wanted.isEmpty()) {
                request.deny()
                return
            }
            delegate.onPermissionRequest(
                this@WebViewSession,
                PermissionPrompt(
                    origin = request.origin.toString(),
                    permissions = wanted,
                    grant = { granted ->
                        val resources = request.resources.filter { permissionFor(it) in granted }.toTypedArray()
                        if (resources.isEmpty()) request.deny() else request.grant(resources)
                    },
                    deny = { request.deny() },
                ),
            )
        }

        override fun onGeolocationPermissionsShowPrompt(origin: String, callback: GeolocationPermissions.Callback) {
            delegate.onPermissionRequest(
                this@WebViewSession,
                PermissionPrompt(
                    origin = origin,
                    permissions = listOf(WebPermission.LOCATION),
                    // Never let the engine remember the answer; EVO stores decisions itself.
                    grant = { callback.invoke(origin, true, false) },
                    deny = { callback.invoke(origin, false, false) },
                ),
            )
        }

        override fun onJsAlert(view: WebView, url: String, message: String, result: JsResult): Boolean =
            dialog(JsDialogType.ALERT, url, message, null, { result.confirm() }, { result.cancel() })

        override fun onJsConfirm(view: WebView, url: String, message: String, result: JsResult): Boolean =
            dialog(JsDialogType.CONFIRM, url, message, null, { result.confirm() }, { result.cancel() })

        override fun onJsPrompt(view: WebView, url: String, message: String, defaultValue: String?, result: JsPromptResult): Boolean =
            dialog(JsDialogType.PROMPT, url, message, defaultValue, { result.confirm(it.orEmpty()) }, { result.cancel() })

        override fun onJsBeforeUnload(view: WebView, url: String, message: String, result: JsResult): Boolean =
            dialog(JsDialogType.BEFORE_UNLOAD, url, message, null, { result.confirm() }, { result.cancel() })

        private fun dialog(type: JsDialogType, url: String, message: String, defaultValue: String?, confirm: (String?) -> Unit, cancel: () -> Unit): Boolean {
            delegate.onJsDialog(this@WebViewSession, JsDialogRequest(type, hostOf(url) ?: url, message.take(4_000), defaultValue, confirm, cancel))
            return true
        }
    }

    private fun permissionFor(resource: String): WebPermission? = when (resource) {
        PermissionRequest.RESOURCE_VIDEO_CAPTURE -> WebPermission.CAMERA
        PermissionRequest.RESOURCE_AUDIO_CAPTURE -> WebPermission.MICROPHONE
        PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID -> WebPermission.PROTECTED_MEDIA
        else -> null
    }

    private fun errorKind(code: Int, description: String): PageErrorKind = when {
        !engine.isOnline() || description.contains("ERR_INTERNET_DISCONNECTED") -> PageErrorKind.OFFLINE
        code == WebViewClient.ERROR_HOST_LOOKUP || description.contains("ERR_NAME_NOT_RESOLVED") -> PageErrorKind.DNS
        code == WebViewClient.ERROR_TIMEOUT -> PageErrorKind.TIMEOUT
        // A proxy that couldn't connect; WebView files this under SSL, but no certificate is at fault.
        description.contains("ERR_TUNNEL_CONNECTION_FAILED") || description.contains("ERR_PROXY_CONNECTION_FAILED") ->
            PageErrorKind.CONNECTION
        code == WebViewClient.ERROR_FAILED_SSL_HANDSHAKE || description.contains("ERR_CERT_") || description.contains("ERR_SSL_") -> PageErrorKind.SSL
        code == WebViewClient.ERROR_UNSUPPORTED_SCHEME -> PageErrorKind.UNSUPPORTED
        code == WebViewClient.ERROR_UNSAFE_RESOURCE -> PageErrorKind.SAFE_BROWSING
        code == WebViewClient.ERROR_CONNECT || code == WebViewClient.ERROR_IO -> PageErrorKind.CONNECTION
        else -> PageErrorKind.GENERIC
    }

    private fun sslReason(error: SslError): String = when (error.primaryError) {
        SslError.SSL_EXPIRED -> "The certificate has expired"
        SslError.SSL_IDMISMATCH -> "The certificate is for a different site"
        SslError.SSL_UNTRUSTED -> "The certificate authority is not trusted"
        SslError.SSL_NOTYETVALID -> "The certificate is not yet valid"
        SslError.SSL_DATE_INVALID -> "The certificate date is invalid"
        else -> "The certificate is invalid"
    }

    private fun sameDocument(a: String, b: String) = a.substringBefore('#').trimEnd('/') == b.substringBefore('#').trimEnd('/')

    private companion object {
        /** Android's WebView has no switch for these, so they go out only with pages EVO itself opens. */
        val PRIVACY_HEADERS = mapOf("DNT" to "1", "Sec-GPC" to "1")

        private const val MAX_STATE_ENTRIES = 512
        private const val MAX_STATE_ENTRY_BYTES = 32 * 1024 * 1024
    }
}
