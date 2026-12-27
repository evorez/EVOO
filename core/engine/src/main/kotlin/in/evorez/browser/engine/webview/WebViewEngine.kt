package `in`.evorez.browser.engine.webview

import android.annotation.SuppressLint
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.ServiceWorkerClient
import android.webkit.ServiceWorkerController
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewDatabase
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import `in`.evorez.browser.engine.BrowserEngine
import `in`.evorez.browser.engine.DocumentView
import `in`.evorez.browser.engine.EngineCapabilities
import `in`.evorez.browser.engine.EngineSession
import `in`.evorez.browser.engine.InterceptDecision
import `in`.evorez.browser.engine.ProfileKind
import `in`.evorez.browser.engine.ResourceRequest
import `in`.evorez.browser.engine.SessionConfig
import `in`.evorez.browser.engine.SessionDelegate
import java.io.ByteArrayInputStream

/**
 * Android System WebView implementation. Private tabs use a separate androidx.webkit
 * Profile (isolated cookies, storage and cache) that is wiped when the private session
 * ends and deleted on the next process start.
 */
class WebViewEngine(context: Context) : BrowserEngine {
    private val app = context.applicationContext

    /** Credentials for the app's own proxy, so WebView never asks the user for them. */
    var proxyCredentials: ((host: String, realm: String) -> Pair<String, String>?)? = null

    /** Requests made by service workers have no owning tab. Called off the main thread. */
    @Volatile
    var serviceWorkerInterceptor: ((ResourceRequest) -> InterceptDecision)? = null

    override val capabilities: EngineCapabilities by lazy {
        val info = WebViewCompat.getCurrentWebViewPackage(app)
        EngineCapabilities(
            privateProfiles = WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE),
            documentStartScripts = WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT),
            mediaBridge = WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER),
            algorithmicDarkening = WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING),
            safeBrowsing = WebViewFeature.isFeatureSupported(WebViewFeature.SAFE_BROWSING_ENABLE),
            enginePackage = info?.packageName ?: "unknown",
            engineVersion = info?.versionName ?: "unknown",
        )
    }

    internal val baseUserAgent: String by lazy { WebSettings.getDefaultUserAgent(app) }

    private var privateProfileName = newPrivateName()
    private var privateProfileUsed = false
    private val attachedProfiles = mutableSetOf<String>()

    init {
        deleteStalePrivateProfiles()
        attachServiceWorkerClient(ServiceWorkerController.getInstance())
    }

    override fun defaultUserAgent(context: Context): String = UserAgents.mobile(baseUserAgent)

    override fun createSession(context: Context, profile: ProfileKind, config: SessionConfig, delegate: SessionDelegate): EngineSession {
        require(profile == ProfileKind.Normal || capabilities.privateProfiles) { "Private profiles are not supported" }
        return WebViewSession(this, context, profile, config, delegate)
    }

    // Every profile call below is reached only when MULTI_PROFILE is supported
    // (see `capabilities.privateProfiles`), which lint can't follow.
    @SuppressLint("RequiresFeature")
    internal fun bindPrivateProfile(webView: WebView) {
        WebViewCompat.setProfile(webView, privateProfileName)
        if (!privateProfileUsed) {
            privateProfileUsed = true
            val profile = ProfileStore.getInstance().getOrCreateProfile(privateProfileName)
            attachServiceWorkerClient(profile.serviceWorkerController)
        }
    }

    /** Binds a fresh WebView to a named user profile, creating its store on first use. */
    @SuppressLint("RequiresFeature")
    internal fun bindNamedProfile(webView: WebView, name: String) {
        WebViewCompat.setProfile(webView, name)
        if (attachedProfiles.add(name)) {
            val profile = ProfileStore.getInstance().getOrCreateProfile(name)
            attachServiceWorkerClient(profile.serviceWorkerController)
        }
    }

    @SuppressLint("RequiresFeature")
    internal fun cookieManager(profile: ProfileKind): CookieManager = when (profile) {
        ProfileKind.Normal -> CookieManager.getInstance()
        ProfileKind.Private -> ProfileStore.getInstance().getOrCreateProfile(privateProfileName).cookieManager
        is ProfileKind.Named ->
            if (capabilities.privateProfiles) ProfileStore.getInstance().getOrCreateProfile(profile.storeName).cookieManager
            else CookieManager.getInstance()
    }

    @SuppressLint("RequiresFeature")
    override fun endPrivateSession() {
        if (!privateProfileUsed || !capabilities.privateProfiles) return
        val profile = ProfileStore.getInstance().getOrCreateProfile(privateProfileName)
        profile.cookieManager.removeAllCookies(null)
        profile.webStorage.deleteAllData()
        profile.geolocationPermissions.clearAll()
        // A fresh name guarantees the next private session starts empty; the old
        // profile is deleted from disk on the next process start.
        privateProfileName = newPrivateName()
        privateProfileUsed = false
    }

    @SuppressLint("RequiresFeature")
    private fun deleteStalePrivateProfiles() {
        if (!capabilities.privateProfiles) return
        val store = ProfileStore.getInstance()
        store.allProfileNames.filter { it.startsWith(PRIVATE_PREFIX) }.forEach { name ->
            runCatching { store.deleteProfile(name) }
        }
    }

    private fun attachServiceWorkerClient(controller: ServiceWorkerController) {
        controller.setServiceWorkerClient(object : ServiceWorkerClient() {
            override fun shouldInterceptRequest(request: WebResourceRequest): WebResourceResponse? {
                val interceptor = serviceWorkerInterceptor ?: return null
                val info = ResourceRequest(request.url.toString(), request.method ?: "GET", false, request.requestHeaders ?: emptyMap())
                return if (interceptor(info) == InterceptDecision.Block) blockedResponse() else null
            }
        })
        controller.serviceWorkerWebSettings.apply {
            allowFileAccess = false
            allowContentAccess = false
        }
    }

    @SuppressLint("RequiresFeature")
    override fun clearBrowsingData(cookies: Boolean, cache: Boolean, storage: Boolean, context: Context, profile: ProfileKind) {
        val named = when (profile) {
            ProfileKind.Normal -> null
            ProfileKind.Private ->
                if (capabilities.privateProfiles) ProfileStore.getInstance().getOrCreateProfile(privateProfileName) else null
            is ProfileKind.Named ->
                if (capabilities.privateProfiles) ProfileStore.getInstance().getOrCreateProfile(profile.storeName) else null
        }
        if (cookies) {
            val manager = named?.cookieManager ?: CookieManager.getInstance()
            manager.removeAllCookies(null)
            flushExecutor.execute { manager.flush() }
        }
        if (storage) {
            if (named != null) {
                named.webStorage.deleteAllData()
                named.geolocationPermissions.clearAll()
            } else {
                WebStorage.getInstance().deleteAllData()
                GeolocationPermissions.getInstance().clearAll()
                WebViewDatabase.getInstance(app).clearHttpAuthUsernamePassword()
            }
        }
        if (cache) {
            WebView(context).apply {
                when (profile) {
                    ProfileKind.Private -> if (capabilities.privateProfiles) bindPrivateProfile(this)
                    is ProfileKind.Named -> if (capabilities.privateProfiles) bindNamedProfile(this, profile.storeName)
                    ProfileKind.Normal -> Unit
                }
                clearCache(true)
                clearFormData()
                destroy()
            }
        }
    }

    override fun createDocumentView(
        context: Context,
        profile: ProfileKind,
        intercept: (ResourceRequest) -> InterceptDecision,
        onLink: (String) -> Unit,
    ): DocumentView {
        require(profile == ProfileKind.Normal || capabilities.privateProfiles) { "Private profiles are not supported" }
        val webView = WebView(context)
        webView.importantForAutofill = android.view.View.IMPORTANT_FOR_AUTOFILL_YES
        when (profile) {
            ProfileKind.Private -> bindPrivateProfile(webView)
            is ProfileKind.Named -> bindNamedProfile(webView, profile.storeName)
            ProfileKind.Normal -> Unit
        }
        return WebViewDocument(webView, intercept, onLink) { host, realm -> proxyCredentials?.invoke(host, realm) }
    }

    override fun cookieSource(profile: ProfileKind): (String) -> String? {
        if (profile == ProfileKind.Private && !capabilities.privateProfiles) return { null }
        val manager = cookieManager(profile)
        return { url -> manager.getCookie(url) }
    }

    @SuppressLint("RequiresFeature")
    override fun clearSiteData(url: String, profile: ProfileKind) {
        val uri = android.net.Uri.parse(url)
        val host = uri.host ?: return
        val manager = cookieManager(profile)
        val labels = host.split('.')
        val parents = (0 until (labels.size - 1).coerceAtLeast(1)).map { labels.drop(it).joinToString(".") }
        // Every origin this site's data can live on: the host, its parents, the www twin, both schemes.
        val hosts = (listOf(host) + parents + "www.$host").distinct()
        val paths = listOf("/", uri.path?.takeIf { it.isNotEmpty() } ?: "/").distinct()
        val storage = when (profile) {
            ProfileKind.Normal -> WebStorage.getInstance()
            ProfileKind.Private -> if (capabilities.privateProfiles) {
                ProfileStore.getInstance().getOrCreateProfile(privateProfileName).webStorage
            } else null
            is ProfileKind.Named -> if (capabilities.privateProfiles) {
                ProfileStore.getInstance().getOrCreateProfile(profile.storeName).webStorage
            } else null
        }
        for (h in hosts) for (scheme in listOf("https", "http")) {
            val originUrl = "$scheme://$h/"
            val names = manager.getCookie(originUrl)
                ?.split(';')?.map { it.substringBefore('=').trim() }?.filter { it.isNotEmpty() }.orEmpty()
            // The jar does not reveal each cookie's domain and path, so expire every candidate scope.
            for (name in names) for (domain in listOf<String?>(null) + parents) for (path in paths) {
                val scope = if (domain == null) "" else "; Domain=$domain"
                manager.setCookie(originUrl, "$name=; Max-Age=0; Path=$path$scope")
            }
            storage?.deleteOrigin("$scheme://$h")
        }
        // The exact authority (port included) the page was loaded from.
        storage?.deleteOrigin("${uri.scheme}://${uri.encodedAuthority}")
        flushExecutor.execute { manager.flush() }
    }

    @SuppressLint("RequiresFeature")
    override fun deleteProfileStore(name: String): Boolean {
        if (!capabilities.privateProfiles || name.isEmpty()) return false
        val store = ProfileStore.getInstance()
        if (name !in store.allProfileNames) return true
        return runCatching { store.deleteProfile(name) }.getOrDefault(false)
    }

    private val flushExecutor = java.util.concurrent.Executors.newSingleThreadExecutor { task ->
        Thread(task, "evo-cookie-flush").apply { isDaemon = true }
    }

    override fun flush() = CookieManager.getInstance().flush()

    internal fun isOnline(): Boolean {
        val manager = app.getSystemService(ConnectivityManager::class.java) ?: return true
        val capabilities = manager.getNetworkCapabilities(manager.activeNetwork ?: return false) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    internal companion object {
        const val PRIVATE_PREFIX = "evo-private-"
        private var counter = 0

        fun newPrivateName() = PRIVATE_PREFIX + System.currentTimeMillis() + "-" + (counter++)

        fun blockedResponse(): WebResourceResponse = WebResourceResponse(
            "text/plain", "utf-8", 200, "Blocked by EVO",
            mapOf("Access-Control-Allow-Origin" to "*"), ByteArrayInputStream(ByteArray(0)),
        )

        private val IMAGE_EXTENSIONS = listOf(".png", ".jpg", ".jpeg", ".gif", ".webp", ".svg", ".avif", ".ico", ".bmp")

        // 1x1 transparent GIF: blocked images show nothing instead of a broken-image glyph.
        private val TRANSPARENT_GIF = byteArrayOf(
            0x47, 0x49, 0x46, 0x38, 0x39, 0x61, 0x01, 0x00, 0x01, 0x00, 0x80.toByte(), 0x00, 0x00,
            0xff.toByte(), 0xff.toByte(), 0xff.toByte(), 0x00, 0x00, 0x00, 0x21, 0xf9.toByte(), 0x04,
            0x01, 0x00, 0x00, 0x00, 0x00, 0x2c, 0x00, 0x00, 0x00, 0x00, 0x01, 0x00, 0x01, 0x00, 0x00,
            0x02, 0x02, 0x44, 0x01, 0x00, 0x3b,
        )

        /** Blocked response tuned to the request: images get a transparent pixel, everything else empty text. */
        fun blockedResponseFor(request: ResourceRequest): WebResourceResponse {
            val path = request.url.substringBefore('?').substringBefore('#').lowercase()
            val accept = request.headers.entries.firstOrNull { it.key.equals("Accept", true) }?.value.orEmpty()
            val isImage = accept.contains("image/") || IMAGE_EXTENSIONS.any(path::endsWith)
            return if (isImage) {
                WebResourceResponse(
                    "image/gif", "utf-8", 200, "Blocked by EVO",
                    mapOf("Access-Control-Allow-Origin" to "*"), ByteArrayInputStream(TRANSPARENT_GIF),
                )
            } else {
                blockedResponse()
            }
        }
    }
}
