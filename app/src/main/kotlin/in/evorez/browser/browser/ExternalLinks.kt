package `in`.evorez.browser.browser

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.net.toUri

/** Turns non-web links (tel:, mailto:, intent:, app schemes) into safe intents. */
object ExternalLinks {
    data class Target(val intent: Intent?, val appName: String?, val fallbackUrl: String?)

    fun resolve(context: Context, url: String): Target {
        var fallback: String? = null
        val intent = runCatching {
            if (url.startsWith("intent:", ignoreCase = true)) {
                Intent.parseUri(url, Intent.URI_INTENT_SCHEME).also { parsed ->
                    fallback = parsed.getStringExtra("browser_fallback_url")
                        ?.takeIf { it.startsWith("https://") || it.startsWith("http://") }
                    parsed.removeExtra("browser_fallback_url")
                }
            } else {
                Intent(Intent.ACTION_VIEW, url.toUri())
            }
        }.getOrNull() ?: return Target(null, null, null)

        // Web pages may only start activities that opted in to being launched from a browser,
        // and may never pick a specific (possibly private) component.
        intent.addCategory(Intent.CATEGORY_BROWSABLE)
        intent.component = null
        intent.selector = null
        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK
        if (intent.data?.scheme in setOf("file", "content")) return Target(null, null, fallback)

        val info = context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
        if (info?.activityInfo?.packageName == context.packageName) return Target(null, null, fallback)
        val name = info?.takeIf { it.activityInfo.packageName != context.packageName && it.activityInfo.name != RESOLVER }
            ?.loadLabel(context.packageManager)?.toString()
        return Target(intent, name, fallback)
    }

    private const val RESOLVER = "com.android.internal.app.ResolverActivity"
}
