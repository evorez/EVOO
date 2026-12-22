package `in`.evorez.browser.blocker

/**
 * Android's WebView does not tell us why a resource is requested, so the type is
 * inferred from the Accept header and file extension. Unknown requests are treated
 * as possible XHR, beacon or "other" loads.
 */
object RequestTypes {
    private val extensions = mapOf(
        "js" to ResourceTypes.SCRIPT, "mjs" to ResourceTypes.SCRIPT,
        "css" to ResourceTypes.STYLESHEET,
        "png" to ResourceTypes.IMAGE, "jpg" to ResourceTypes.IMAGE, "jpeg" to ResourceTypes.IMAGE, "gif" to ResourceTypes.IMAGE,
        "webp" to ResourceTypes.IMAGE, "svg" to ResourceTypes.IMAGE, "avif" to ResourceTypes.IMAGE, "ico" to ResourceTypes.IMAGE, "bmp" to ResourceTypes.IMAGE,
        "woff" to ResourceTypes.FONT, "woff2" to ResourceTypes.FONT, "ttf" to ResourceTypes.FONT, "otf" to ResourceTypes.FONT, "eot" to ResourceTypes.FONT,
        "mp4" to ResourceTypes.MEDIA, "webm" to ResourceTypes.MEDIA, "m3u8" to ResourceTypes.MEDIA, "mp3" to ResourceTypes.MEDIA,
        "m4a" to ResourceTypes.MEDIA, "m4s" to ResourceTypes.MEDIA, "ogg" to ResourceTypes.MEDIA, "aac" to ResourceTypes.MEDIA,
        "swf" to ResourceTypes.OBJECT,
    )

    fun infer(url: String, headers: Map<String, String>, isMainFrame: Boolean): Int {
        if (isMainFrame) return ResourceTypes.DOCUMENT
        val accept = headers.entries.firstOrNull { it.key.equals("Accept", true) }?.value.orEmpty().lowercase()
        val path = url.substringBefore('?').substringBefore('#')
        val extension = path.substringAfterLast('/').substringAfterLast('.', "").lowercase()
        extensions[extension]?.let { return it }
        return when {
            accept.startsWith("text/html") -> ResourceTypes.SUBDOCUMENT
            accept.startsWith("text/css") -> ResourceTypes.STYLESHEET
            accept.startsWith("image/") -> ResourceTypes.IMAGE
            accept.startsWith("video/") || accept.startsWith("audio/") -> ResourceTypes.MEDIA
            headers.keys.any { it.equals("Range", true) } -> ResourceTypes.MEDIA
            else -> ResourceTypes.XHR or ResourceTypes.PING or ResourceTypes.OTHER or ResourceTypes.SCRIPT
        }
    }
}
