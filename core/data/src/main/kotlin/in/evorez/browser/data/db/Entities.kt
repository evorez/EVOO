package `in`.evorez.browser.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "bookmarks", indices = [Index("parentId"), Index("url")])
data class BookmarkEntity(
    @PrimaryKey val id: String,
    val parentId: String,
    val title: String,
    val url: String?,
    val isFolder: Boolean,
    val position: Int,
    val favorite: Boolean,
    val createdAt: Long,
    /** Comma-separated, as [in.evorez.browser.model.Tags] writes them. */
    @ColumnInfo(defaultValue = "") val tags: String = "",
)

@Entity(tableName = "history", indices = [Index("visitedAt"), Index("url")])
data class HistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val url: String,
    val title: String,
    val visitedAt: Long,
)

@Entity(tableName = "site_settings")
data class SiteSettingsEntity(
    @PrimaryKey val host: String,
    val blockingEnabled: Boolean?,
    val javaScript: Boolean?,
    val blockThirdPartyCookies: Boolean?,
    val popups: Boolean?,
    val desktopMode: Boolean?,
    val zoomPercent: Int?,
    val camera: String?,
    val microphone: String?,
    val location: String?,
    val protectedMedia: String?,
)

@Entity(tableName = "downloads", indices = [Index("createdAt")])
data class DownloadEntity(
    @PrimaryKey val id: String,
    val url: String,
    val fileName: String,
    val mimeType: String,
    val totalBytes: Long,
    val receivedBytes: Long,
    val status: String,
    val targetUri: String?,
    val userAgent: String,
    val referrer: String?,
    val validator: String?,
    val createdAt: Long,
    val error: String?,
)

@Entity(tableName = "articles", indices = [Index("url", unique = true)])
data class ArticleEntity(
    @PrimaryKey val id: String,
    val url: String,
    val title: String,
    val excerpt: String,
    val fileName: String,
    val savedAt: Long,
    val read: Boolean,
)

@Entity(tableName = "stats")
data class StatsEntity(
    @PrimaryKey val day: Long,
    val adsBlocked: Long,
    val trackersBlocked: Long,
    val httpsUpgrades: Long,
)
