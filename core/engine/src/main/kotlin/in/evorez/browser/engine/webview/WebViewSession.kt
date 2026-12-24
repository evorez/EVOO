package `in`.evorez.browser.engine.webview

import android.annotation.SuppressLint
import android.content.Context
import android.content.MutableContextWrapper
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.http.SslCertificate
import android.net.http.SslError
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.print.PrintDocumentAdapter
import android.view.ContextThemeWrapper
import android.view.View
import android.view.ViewGroup
import android.webkit.GeolocationPermissions
import android.webkit.HttpAuthHandler
import android.webkit.JsPromptResult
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
    config: SessionConfig,
    override var delegate: SessionDelegate,
) : EngineSession {
    private val contextWrapper = MutableContextWrapper(context)
    private val webView = EvoWebView(
        ContextThemeWrapper(
            contextWrapper,
            if (config.darken) android.R.style.Theme_Material_NoActionBar else android.R.style.Theme_Material_Light_NoActionBar,
        ),
        incognito = profile == ProfileKind.PRIVATE,
    )
    private val mutableState = MutableStateFlow(PageState())
    private val mutableFind = MutableStateFlow(FindResult())
    override val state: StateFlow<PageState> = mutableState.asStateFlow()
    override val findResult: StateFlow<FindResult> = mutableFind.asStateFlow()
    override val view: View get() = webView

    private val handler = Handler(Looper.getMainLooper())
    private val startScripts = HashMap<String, Pair<String, ScriptHandler>>()
    private var mediaReply: JavaScriptReplyProxy? = null

    /** Origin of the frame [mediaReply] belongs to, or null when that is the page itself. */
    private var mediaFrame: String? = null
    private var videoOnly = false

    /**
     * The page's JS has reported a scroll (see Scripts): from then on it is the
     * scroll source, since it also hears nested scrollers the WebView's own
     * scroll events miss. Reset per page, so a bridge-less page falls back.
     */
    private var jsScrollReported = false

    /** The zoom the user asked for, and the one set aside while only a video is showing. */
    private var configuredTextZoom = 100
    private var zoomBeforeVideoOnly: Int? = null

    /** Whether the colours in [state] are this page's, and not still those of the one before. */
    private var colorsRead = false
    private var desktopSite = false
    private var forceZoom = false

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
        // The profile must be assigned before the WebView is used for anything else.
        if (profile == ProfileKind.PRIVATE) engine.bindPrivateProfile(webView)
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
        webView.scrollListener = { y, delta ->
            // Once the page's own scroll reporting flows it covers this too;
            // counting both would double every delta.
            if (!jsScrollReported) delegate.onScroll(this, y, delta)
            handler.removeCallbacks(readColors)
            handler.postDelayed(readColors, SETTLE_MILLIS)
        }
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
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            builtInZoomControls = true
            displayZoomControls = false
            useWideViewPort = true
            loadWithOverviewMode = true
            mediaPlaybackRequiresUserGesture = true
        }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST)) {
            // An empty allow list: send X-Requested-With to no origin.
            WebSettingsCompat.setRequestedWithHeaderOriginAllowList(webView.settings, emptySet())
        }
    }

    override fun configure(config: SessionConfig) {
        val settings = webView.settings
        settings.javaScriptEnabled = config.javaScript
        configuredTextZoom = config.textZoom
        // While the page shows nothing but its video (picture-in-picture), the
        // user's text zoom must not shrink the video with the text: see setVideoOnly.
        settings.textZoom = if (videoOnly) 100 else config.textZoom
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
        update { copy(error = null) }
        requestedAt = SystemClock.elapsedRealtime()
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

    override fun setVideoOnly(on: Boolean) {
        if (videoOnly == on || destroyed) return
        videoOnly = on
        // Decouple the video from the text zoom: at, say, 50% site zoom the
        // stretched <video> would otherwise render at half size inside the
        // small window, with great black bars around it. The page's own zoom
        // comes back when the small window closes.
        if (on) {
            if (zoomBeforeVideoOnly == null) zoomBeforeVideoOnly = configuredTextZoom
            // Entering the small window: the page's text zoom must not shrink
            // the video with the text, so pin it to 100 for the duration.
            webView.settings.textZoom = 100
        } else {
            // Leaving restores the zoom the page was configured with.
            webView.settings.textZoom = configuredTextZoom
            zoomBeforeVideoOnly = null
        }
        webView.requestLayout()
        sendMediaCommand(if (on) "only:1" else "only:0")
        // Stretch every video to the small window on entry (and put the page
        // back on exit); a video inside a frame gets its frame stretched too.
        evaluate(if (on) Scripts.PIP_ALL_ON else Scripts.PIP_ALL_OFF)
        val frame = mediaFrame
        if (!on) evaluate(Scripts.FRAME_BACK) else if (frame != null) evaluate(Scripts.frameOnly(frame))
    }

    override fun saveState(): ByteArray? {
        val bundle = Bundle()
        webView.saveState(bundle) ?: return null
        val entries = bundle.keySet().mapNotNull { key -> bundle.getByteArray(key)?.let { key to it } }
        if (entries.isEmpty()) return null
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.writeInt(entries.size)
            entries.forEach { (key, value) ->
                out.writeUTF(key)
                out.writeInt(value.size)
                out.write(value)
            }
        }
        return bytes.toByteArray()
    }

    override fun restoreState(state: ByteArray): Boolean = runCatching {
        val bundle = Bundle()
        DataInputStream(ByteArrayInputStream(state)).use { input ->
            repeat(input.readInt()) {
                val key = input.readUTF()
                val value = ByteArray(input.readInt())
                input.readFully(value)
                bundle.putByteArray(key, value)
            }
        }
        webView.restoreState(bundle) != null
    }.getOrDefault(false)

    override fun captureThumbnail(maxWidthPx: Int): Bitmap? {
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

    override fun destroy() {
        if (destroyed) return
        destroyed = true
        handler.removeCallbacksAndMessages(null)
        (webView.parent as? ViewGroup)?.removeView(webView)
        webView.scrollListener = null
        webView.pullListener = null
        webView.stopLoading()
        webView.webChromeClient = null
        webView.webViewClient = DetachedClient()
        webView.setDownloadListener(null)
        if (profile == ProfileKind.PRIVATE) {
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

    private val readColors = Runnable {
        if (destroyed || videoOnly || !webView.settings.javaScriptEnabled) return@Runnable
        evaluate(Scripts.EDGE_COLORS) { raw ->
            val (top, bottom) = raw.orEmpty().removeSurrounding("\"").let { it.substringBefore('|', "") to it.substringAfter('|', "") }
            val first = !colorsRead
            colorsRead = true
            // A picture at an edge says nothing about its colour, so the last one this page had stays.
            update {
                copy(topColor = CssColor.parse(top) ?: topColor.takeUnless { first }, bottomColor = CssColor.parse(bottom) ?: bottomColor.takeUnless { first })
            }
        }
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
        WebViewCompat.addWebMessageListener(webView, Scripts.MEDIA_BRIDGE, setOf("*")) { _, message, source, mainFrame, replyProxy ->
            val data = message.data ?: return@addWebMessageListener
            if (data.length > 2_000) return@addWebMessageListener
            val json = runCatching { JSONObject(data) }.getOrNull() ?: return@addWebMessageListener
            // Scroll reports ride the same bridge but are not media state; only the
            // main frame's scrolling drives the toolbar.
            if (json.has("scrollDelta")) {
                if (mainFrame) {
                    jsScrollReported = true
                    val delta = json.optInt("scrollDelta")
                    if (delta != 0) delegate.onScroll(this@WebViewSession, json.optInt("scrollY").coerceAtLeast(0), delta)
                }
                return@addWebMessageListener
            }
            val media = MediaState(
                playing = json.optBoolean("playing"),
                isVideo = json.optBoolean("video"),
                width = json.optInt("width").coerceIn(0, 16_384),
                height = json.optInt("height").coerceIn(0, 16_384),
                muted = json.optBoolean("muted"),
                title = json.optString("title").take(200).ifEmpty { mutableState.value.title },
            )
            val frame = if (mainFrame) null else source.toString()
            // Another frame starting to play doesn't take over the small window.
            if (videoOnly && frame != mediaFrame) return@addWebMessageListener
            mediaReply = replyProxy
            mediaFrame = frame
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
                InterceptDecision.Block -> WebViewEngine.blockedResponse(info.headers)
            }
        }

        override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
            mediaReply = null
            mediaFrame = null
            jsScrollReported = false
            // A new page is a page again: give it its zoom back.
            if (videoOnly) {
                view.settings.textZoom = configuredTextZoom
                zoomBeforeVideoOnly = null
            }
            videoOnly = false
            colorsRead = false
            if (unreachable?.let { sameDocument(it.url, url) } == false) unreachable = null
            if (requestedAt == 0L) requestedAt = SystemClock.elapsedRealtime()
            update {
                copy(
                    url = url, loading = true, progress = 5, error = null,
                    media = MediaState(), security = securityFor(url), certificate = null, loadMillis = null,
                )
            }
            delegate.onPageStarted(this@WebViewSession, url)
        }

        override fun onPageCommitVisible(view: WebView, url: String) {
            refreshNavigation()
            update { copy(certificate = view.certificate?.toInfo(), security = securityFor(url)) }
            delegate.onPageCommitted(this@WebViewSession, url)
            readColors.run()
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
                readColors.run()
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
        /** How long a page rests after scrolling before its edges are looked at again. */
        const val SETTLE_MILLIS = 160L

        /** Android's WebView has no switch for these, so they go out only with pages EVO itself opens. */
        val PRIVACY_HEADERS = mapOf("DNT" to "1", "Sec-GPC" to "1")
    }
}
