package `in`.evorez.browser.blocker

/** Request types as used by filter options; a request may carry several candidates. */
object ResourceTypes {
    const val DOCUMENT = 1
    const val SUBDOCUMENT = 1 shl 1
    const val STYLESHEET = 1 shl 2
    const val SCRIPT = 1 shl 3
    const val IMAGE = 1 shl 4
    const val FONT = 1 shl 5
    const val MEDIA = 1 shl 6
    const val XHR = 1 shl 7
    const val WEBSOCKET = 1 shl 8
    const val PING = 1 shl 9
    const val OBJECT = 1 shl 10
    const val OTHER = 1 shl 11
    const val POPUP = 1 shl 12

    /** Filters without a type option apply to every subresource type. */
    const val DEFAULT = SUBDOCUMENT or STYLESHEET or SCRIPT or IMAGE or FONT or MEDIA or XHR or WEBSOCKET or PING or OBJECT or OTHER

    fun forOption(name: String): Int? = when (name) {
        "script" -> SCRIPT
        "image" -> IMAGE
        "stylesheet", "css" -> STYLESHEET
        "xmlhttprequest", "xhr" -> XHR
        "subdocument", "frame" -> SUBDOCUMENT
        "document", "doc" -> DOCUMENT
        "font" -> FONT
        "media" -> MEDIA
        "object" -> OBJECT
        "ping", "beacon" -> PING
        "websocket" -> WEBSOCKET
        "other" -> OTHER
        "popup" -> POPUP
        else -> null
    }
}

enum class BlockCategory { ADS, TRACKERS, CUSTOM }

internal const val ANCHOR_START = 1
internal const val ANCHOR_END = 2
internal const val ANCHOR_HOST = 4

internal const val PARTY_ANY = 0
internal const val PARTY_THIRD = 1
internal const val PARTY_FIRST = 2

/** Flags for page-level exception options. */
internal const val PAGE_ELEMHIDE = 1
internal const val PAGE_GENERICHIDE = 2

internal class NetworkFilter(
    /** Pattern split on `*`; lower-cased unless [matchCase]. Empty for regex filters. */
    val segments: Array<String>,
    val anchors: Int,
    val types: Int,
    val party: Int,
    val domains: Array<String>?,
    val excludedDomains: Array<String>?,
    val denyAllow: Array<String>?,
    val important: Boolean,
    val matchCase: Boolean,
    val regex: Regex?,
    val pageFlags: Int,
    var category: BlockCategory = BlockCategory.ADS,
)

internal class CosmeticRule(
    val domains: List<String>,
    val excludedDomains: List<String>,
    val selector: String,
    val exception: Boolean,
)

data class ParseStats(
    val network: Int = 0,
    val cosmetic: Int = 0,
    val unsupported: Int = 0,
) {
    operator fun plus(other: ParseStats) = ParseStats(network + other.network, cosmetic + other.cosmetic, unsupported + other.unsupported)
}
