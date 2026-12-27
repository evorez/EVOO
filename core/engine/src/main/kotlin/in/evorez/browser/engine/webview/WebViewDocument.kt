package `in`.evorez.browser.engine.webview

import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.webkit.HttpAuthHandler
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import `in`.evorez.browser.engine.DocumentView
import `in`.evorez.browser.engine.InterceptDecision
import `in`.evorez.browser.engine.ResourceRequest

internal class WebViewDocument(
    private val webView: WebView,
    private val intercept: (ResourceRequest) -> InterceptDecision,
    private val onLink: (String) -> Unit,
    private val proxyCredentials: (String, String) -> Pair<String, String>?,
) : DocumentView {
    override val view: View get() = webView
    override var onScroll: ((Float) -> Unit)? = null
    override var onGone: (() -> Unit)? = null

    private var destroyed = false
    private var baseUrl = ""
    private var progress = 0f

    init {
        webView.settings.apply {
            javaScriptEnabled = false
            domStorageEnabled = false
            allowFileAccess = false
            allowContentAccess = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            setSupportZoom(false)
        }
        webView.setBackgroundColor(Color.TRANSPARENT)
        webView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String?) {
                // Re-rendering after a preference change keeps the reading position.
                val keep = progress
                if (keep > 0f) view.postDelayed({ view.scrollTo(0, (keep * scrollRange()).toInt()) }, 60)
            }

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val url = request.url.toString()
                if ('#' in url && url.substringBefore('#') == baseUrl.substringBefore('#')) return false
                if (url.startsWith("http://") || url.startsWith("https://")) onLink(url)
                return true
            }

            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                val info = ResourceRequest(request.url.toString(), request.method ?: "GET", request.isForMainFrame, request.requestHeaders ?: emptyMap())
                return if (intercept(info) == InterceptDecision.Block) WebViewEngine.blockedResponse() else null
            }

            override fun onReceivedHttpAuthRequest(view: WebView, handler: HttpAuthHandler, host: String, realm: String) {
                val credentials = proxyCredentials(host, realm) ?: return handler.cancel()
                handler.proceed(credentials.first, credentials.second)
            }

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                val gone = onGone
                destroy()
                gone?.invoke()
                return true
            }
        }
        webView.setOnScrollChangeListener { _, _, scrollY, _, _ ->
            val range = scrollRange()
            if (range > 0) {
                progress = (scrollY / range).coerceIn(0f, 1f)
                onScroll?.invoke(progress)
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun scrollRange(): Float = webView.contentHeight * webView.scale - webView.height

    override fun load(html: String, baseUrl: String) {
        if (destroyed) return
        this.baseUrl = baseUrl
        webView.loadDataWithBaseURL(baseUrl, html, "text/html", "utf-8", null)
    }

    override fun destroy() {
        if (destroyed) return
        destroyed = true
        onScroll = null
        onGone = null
        (webView.parent as? ViewGroup)?.removeView(webView)
        webView.stopLoading()
        webView.destroy()
    }
}
