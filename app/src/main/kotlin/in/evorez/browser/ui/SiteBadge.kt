package `in`.evorez.browser.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import `in`.evorez.browser.design.Evo
import `in`.evorez.browser.design.EvoIcon
import `in`.evorez.browser.design.Glyphs
import `in`.evorez.browser.model.asciiHost
import `in`.evorez.browser.model.hostOf
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * A site's own favicon: the cached copy when there is one, Google's favicon service
 * next, the site's own /favicon.ico after that, and a plain globe when nothing answers.
 * EVO never draws the site's initial instead — a letter everywhere looks broken.
 *
 * Loaded once per host per run of the app and shared through [FaviconCache]; every
 * place that used to show the initial (tabs, the tab bar, bookmarks, history,
 * shortcuts) shows this instead.
 */
@Composable
fun FaviconIcon(url: String, size: Dp, modifier: Modifier = Modifier, circleShape: Boolean = false) {
    val host = remember(url) { hostOf(url)?.let(::asciiHost).orEmpty() }
    var bitmap by remember(host) { mutableStateOf(FaviconCache.get(host)) }
    LaunchedEffect(host) {
        if (bitmap == null && host.isNotBlank() && !FaviconCache.hasFailed(host)) {
            val loaded = withContext(Dispatchers.IO) { loadFavicon(host) }
            FaviconCache.put(host, loaded)
            bitmap = loaded
        }
    }
    Box(
        modifier
            .size(size)
            .clip(if (circleShape) CircleShape else RoundedCornerShape(size * 0.26f))
            .background(Evo.colors.surfaceRaised)
            .clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        val icon = bitmap
        if (icon != null) {
            Image(
                icon.asImageBitmap(),
                contentDescription = null,
                // Slightly enlarged: favicons ship with padding, so the mark itself rarely fills its box.
                modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = 1.12f; scaleY = 1.12f },
                contentScale = ContentScale.Crop,
            )
        } else {
            EvoIcon(Glyphs.Globe, null, tint = Evo.colors.textMuted, size = size * 0.62f)
        }
    }
}

/** A site's favicon in a squircle; used wherever a site is named by a small emblem. */

/**
 * Cache-ONLY favicon (FIX-11): returns the already-cached bitmap for the
 * host, or null. Never touches the network and never shows a third-party
 * service — downloads use this so a frame can be decided synchronously at
 * row creation without a fetch (or a pop-in when one finishes).
 */
@Composable
internal fun rememberCachedFavicon(url: String): Bitmap? {
    val host = remember(url) { hostOf(url)?.let(::asciiHost).orEmpty() }
    return remember(host) { if (host.isBlank()) null else FaviconCache.get(host) }
}

@Composable
fun SiteBadge(url: String, title: String, modifier: Modifier = Modifier, size: Dp = 40.dp, circleShape: Boolean = false) {
    FaviconIcon(url, size, modifier, circleShape)
}

/** Favicons fetched this run, by host, including the ones that failed to answer. */
private object FaviconCache {
    private val icons = mutableMapOf<String, Bitmap>()
    private val failed = mutableSetOf<String>()

    @Synchronized
    fun get(host: String): Bitmap? = icons[host]

    @Synchronized
    fun hasFailed(host: String): Boolean = host in failed

    @Synchronized
    fun put(host: String, bitmap: Bitmap?) {
        if (bitmap != null) {
            icons[host] = bitmap
        } else {
            failed += host
        }
    }
}

/**
 * Crops away the transparent padding most favicons ship with, so the mark itself
 * fills its box instead of floating small in the middle.
 */
private fun trimPadding(bitmap: Bitmap): Bitmap {
    val width = bitmap.width
    val height = bitmap.height
    if (width < 8 || height < 8) return bitmap
    val pixels = IntArray(width * height)
    bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
    var left = width
    var top = height
    var right = -1
    var bottom = -1
    for (y in 0 until height) {
        for (x in 0 until width) {
            if ((pixels[y * width + x] ushr 24) > 16) {
                if (x < left) left = x
                if (x > right) right = x
                if (y < top) top = y
                if (y > bottom) bottom = y
            }
        }
    }
    if (right < 0) return bitmap
    val margin = (maxOf(width, height) * 0.06f).toInt()
    val fromX = (left - margin).coerceAtLeast(0)
    val fromY = (top - margin).coerceAtLeast(0)
    val toX = (right + margin).coerceAtMost(width - 1)
    val toY = (bottom + margin).coerceAtMost(height - 1)
    val croppedW = toX - fromX + 1
    val croppedH = toY - fromY + 1
    if (croppedW >= width && croppedH >= height) return bitmap
    return runCatching { Bitmap.createBitmap(bitmap, fromX, fromY, croppedW, croppedH) }.getOrDefault(bitmap)
}

private fun loadFavicon(host: String): Bitmap? {
    val sources = listOf(
        "https://www.google.com/s2/favicons?domain=$host&sz=128",
        "https://$host/favicon.ico",
    )
    for (source in sources) {
        val bitmap = runCatching {
            val connection = (URL(source).openConnection() as? HttpURLConnection) ?: return@runCatching null
            try {
                connection.connectTimeout = 4_000
                connection.readTimeout = 4_000
                connection.instanceFollowRedirects = true
                connection.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 10) AppleWebKit/537.36")
                if (connection.responseCode !in 200..299) {
                    null
                } else {
                    val bytes = connection.inputStream.use { input ->
                        val out = java.io.ByteArrayOutputStream()
                        val buffer = ByteArray(8 * 1024)
                        var total = 0
                        while (total <= 256 * 1024) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            out.write(buffer, 0, read)
                            total += read
                        }
                        out.toByteArray()
                    }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                }
            } finally {
                connection.disconnect()
            }
        }.getOrNull()
        // A 1x1 image is a placeholder for "no icon", not an icon.
        if (bitmap != null && bitmap.width > 1 && bitmap.height > 1) return trimPadding(bitmap)
    }
    return null
}
