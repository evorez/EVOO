package `in`.evorez.browser.downloads

import java.net.URLDecoder

/** Chooses a safe file name from server headers and the URL. */
object FileNames {
    private val extensionsByMime = mapOf(
        "application/pdf" to "pdf", "application/zip" to "zip", "application/json" to "json",
        "application/vnd.android.package-archive" to "apk", "application/epub+zip" to "epub",
        "application/msword" to "doc", "application/vnd.openxmlformats-officedocument.wordprocessingml.document" to "docx",
        "application/vnd.ms-excel" to "xls", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" to "xlsx",
        "application/vnd.openxmlformats-officedocument.presentationml.presentation" to "pptx",
        "image/jpeg" to "jpg", "image/png" to "png", "image/gif" to "gif", "image/webp" to "webp", "image/svg+xml" to "svg", "image/avif" to "avif",
        "text/plain" to "txt", "text/html" to "html", "text/csv" to "csv", "text/calendar" to "ics", "text/vcard" to "vcf",
        "audio/mpeg" to "mp3", "audio/mp4" to "m4a", "audio/ogg" to "ogg", "audio/wav" to "wav",
        "video/mp4" to "mp4", "video/webm" to "webm", "video/quicktime" to "mov",
        "message/rfc822" to "mht", "multipart/related" to "mht",
    )

    private const val MAX_LENGTH = 120

    /** Characters that reorder text, so "gnp.apk" can be made to read as "kpa.png". */
    private val BIDI_CONTROLS = setOf('\u061C', '\u200E', '\u200F') + ('\u202A'..'\u202E') + ('\u2066'..'\u2069')

    fun resolve(url: String, contentDisposition: String?, mimeType: String?): String {
        val name = fromDisposition(contentDisposition)?.let(::sanitize)?.takeIf { it.isNotEmpty() }
            ?: fromUrl(url)?.let(::sanitize)?.takeIf { it.isNotEmpty() }
            ?: "download"
        return withExtension(name, mimeType)
    }

    /** RFC 6266: `filename*` takes precedence over `filename`. */
    fun fromDisposition(header: String?): String? {
        if (header.isNullOrBlank()) return null
        val extended = Regex("filename\\*\\s*=\\s*([\\w-]+)'[\\w-]*'([^;]+)", RegexOption.IGNORE_CASE).find(header)
        if (extended != null) {
            val charset = extended.groupValues[1]
            val encoded = extended.groupValues[2].trim().replace("+", "%2B")
            runCatching { return URLDecoder.decode(encoded, charset) }
        }
        val quoted = Regex("filename\\s*=\\s*\"((?:\\\\.|[^\"\\\\])*)\"", RegexOption.IGNORE_CASE).find(header)
        if (quoted != null) return quoted.groupValues[1].replace(Regex("\\\\(.)"), "$1")
        return Regex("filename\\s*=\\s*([^;]+)", RegexOption.IGNORE_CASE).find(header)?.groupValues?.get(1)?.trim()
    }

    private fun fromUrl(url: String): String? {
        if (url.startsWith("data:") || url.startsWith("blob:")) return null
        val path = url.substringBefore('#').substringBefore('?').substringAfter("://", "").substringAfter('/', "")
        val segment = path.trimEnd('/').substringAfterLast('/')
        if (segment.isEmpty()) return null
        return runCatching { URLDecoder.decode(segment.replace("+", "%2B"), "UTF-8") }.getOrDefault(segment)
    }

    /** Removes path separators, control and reserved characters so the name cannot escape the folder. */
    fun sanitize(name: String): String {
        var clean = name.substringAfterLast('/').substringAfterLast('\\')
            .filterNot { it.isISOControl() || it in "<>:\"|?*" || it in BIDI_CONTROLS }
            .trim().trimStart('.').trim()
        if (clean.length > MAX_LENGTH) {
            val extension = clean.substringAfterLast('.', "").takeIf { it.length in 1..10 }
            clean = if (extension != null) clean.take(MAX_LENGTH - extension.length - 1) + "." + extension else clean.take(MAX_LENGTH)
        }
        return clean
    }

    private fun withExtension(name: String, mimeType: String?): String {
        val mime = mimeType?.substringBefore(';')?.trim()?.lowercase()
        val wanted = extensionsByMime[mime] ?: return name
        val current = name.substringAfterLast('.', "").lowercase()
        // Keep existing extensions; only add one when the name has none (or only a generic ".bin").
        return when {
            current.isEmpty() -> "$name.$wanted"
            current == "bin" && wanted != "bin" -> name.dropLast(3) + wanted
            else -> name
        }
    }

    /** `name (1).ext`, `name (2).ext`, ... until [exists] returns false. */
    fun unique(name: String, exists: (String) -> Boolean): String {
        if (!exists(name)) return name
        val dot = name.lastIndexOf('.').takeIf { it > 0 } ?: name.length
        val stem = name.substring(0, dot)
        val extension = name.substring(dot)
        var i = 1
        while (true) {
            val candidate = "$stem ($i)$extension"
            if (!exists(candidate)) return candidate
            i++
        }
    }
}

/** File types that can run code or install software, which deserve an explicit warning. */
object DangerousFiles {
    private val extensions = setOf(
        "apk", "apks", "apkm", "xapk", "dex", "jar", "so", "exe", "msi", "bat", "cmd", "com", "scr", "pif", "cpl",
        "sh", "bash", "ps1", "vbs", "vbe", "js", "jse", "wsf", "hta", "lnk", "reg", "dmg", "pkg", "deb", "rpm", "iso", "img", "docm", "xlsm", "pptm",
    )
    private val mimeTypes = setOf("application/vnd.android.package-archive", "application/x-msdownload", "application/x-sh", "application/java-archive")

    fun isDangerous(fileName: String, mimeType: String?): Boolean =
        fileName.substringAfterLast('.', "").lowercase() in extensions || mimeType?.substringBefore(';')?.trim()?.lowercase() in mimeTypes
}
