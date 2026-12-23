package `in`.evorez.browser.model

import kotlinx.serialization.Serializable

/** Root folder id for bookmarks. */
const val BOOKMARK_ROOT = "root"

@Serializable
data class Bookmark(
    val id: String,
    val parentId: String = BOOKMARK_ROOT,
    val title: String,
    val url: String? = null,
    val isFolder: Boolean = false,
    val position: Int = 0,
    val favorite: Boolean = false,
    val createdAt: Long = 0,
    val tags: List<String> = emptyList(),
)

@Serializable
data class HistoryEntry(
    val id: Long = 0,
    val url: String,
    val title: String,
    val visitedAt: Long,
)

/** Per-site overrides. A null value means "follow the global setting". */
@Serializable
data class SiteSettings(
    val host: String,
    val blockingEnabled: Boolean? = null,
    val javaScript: Boolean? = null,
    val blockThirdPartyCookies: Boolean? = null,
    val popups: Boolean? = null,
    val desktopMode: Boolean? = null,
    val zoomPercent: Int? = null,
    val camera: PermissionDecision? = null,
    val microphone: PermissionDecision? = null,
    val location: PermissionDecision? = null,
    val protectedMedia: PermissionDecision? = null,
) {
    val isDefault: Boolean
        get() = this == SiteSettings(host)
}

@Serializable
enum class DownloadStatus { QUEUED, RUNNING, PAUSED, COMPLETED, FAILED, CANCELLED }

@Serializable
data class DownloadRecord(
    val id: String,
    val url: String,
    val fileName: String,
    val mimeType: String,
    val totalBytes: Long = -1,
    val receivedBytes: Long = 0,
    val status: DownloadStatus = DownloadStatus.QUEUED,
    /** Content or file URI of the destination once created. */
    val targetUri: String? = null,
    val userAgent: String = "",
    val referrer: String? = null,
    /** Validator (ETag or Last-Modified) used to resume safely. */
    val validator: String? = null,
    val createdAt: Long = 0,
    val error: String? = null,
)

@Serializable
data class SavedArticle(
    val id: String,
    val url: String,
    val title: String,
    val excerpt: String,
    val fileName: String,
    val savedAt: Long,
    val read: Boolean = false,
)

/** Real blocking and upgrade events, aggregated per calendar day (epoch day). */
data class DailyStats(val day: Long, val adsBlocked: Long, val trackersBlocked: Long, val httpsUpgrades: Long)
