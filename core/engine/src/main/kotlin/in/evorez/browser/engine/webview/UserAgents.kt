package `in`.evorez.browser.engine.webview

/** Derives browser-style user agents from the WebView default. */
object UserAgents {
    private val CHROME_VERSION = Regex("Chrome/(\\d+)")

    /** Drops the WebView markers so sites treat EVO as a regular mobile browser. */
    fun mobile(webViewUa: String): String =
        webViewUa.replace("; wv", "").replace("Version/4.0 ", "")

    fun desktop(webViewUa: String, platform: String = "X11; Linux x86_64"): String {
        val major = CHROME_VERSION.find(webViewUa)?.groupValues?.get(1) ?: "140"
        return "Mozilla/5.0 ($platform) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$major.0.0.0 Safari/537.36"
    }

    const val IPHONE = "Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Mobile/15E148 Safari/604.1"
    const val MAC = "Macintosh; Intel Mac OS X 10_15_7"
}
