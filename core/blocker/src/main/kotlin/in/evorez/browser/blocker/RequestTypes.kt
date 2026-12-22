package `in`.evorez.browser.blocker

/**
 * Android's WebView does not tell us why a resource is requested, so the type is
 * inferred from the headers and file extension. Unknown requests are treated as
 * possible XHR, script or "other" loads.
 *
 * Never as possible pings: rules that only target pings cover whole hosts, even a
 * site's own, and EasyPrivacy has one for every third party. Guessing would block
 * any extensionless request they match, such as payment and sign-in scripts.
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
        // Hyperlink auditing (<a ping>) is the one kind of ping that says it is one.
        val isPing = headers.any { (name, value) ->
            name.equals("Ping-To", true) || name.equals("Content-Type", true) && value.startsWith("text/ping", true)
        }
        if (isPing) return ResourceTypes.PING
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
            else -> ResourceTypes.XHR or ResourceTypes.OTHER or ResourceTypes.SCRIPT
        }
    }
}
