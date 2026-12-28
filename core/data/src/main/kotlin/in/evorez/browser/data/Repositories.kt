package `in`.evorez.browser.data

import `in`.evorez.browser.data.db.ArticleEntity
import `in`.evorez.browser.data.db.BookmarkEntity
import `in`.evorez.browser.data.db.DownloadEntity
import `in`.evorez.browser.data.db.BookmarkDao
import `in`.evorez.browser.data.db.EvoDatabase
import `in`.evorez.browser.data.db.HistoryDao
import `in`.evorez.browser.data.db.SiteSettingsDao
import `in`.evorez.browser.data.db.FrequentSite
import `in`.evorez.browser.data.db.HistoryEntity
import `in`.evorez.browser.data.db.SiteSettingsEntity
import `in`.evorez.browser.model.BOOKMARK_ROOT
import `in`.evorez.browser.model.Bookmark
import `in`.evorez.browser.model.DailyStats
import `in`.evorez.browser.model.DownloadRecord
import `in`.evorez.browser.model.DownloadStatus
import `in`.evorez.browser.model.HistoryEntry
import `in`.evorez.browser.model.PermissionDecision
import `in`.evorez.browser.model.SavedArticle
import `in`.evorez.browser.model.SiteSettings
import `in`.evorez.browser.model.Tags
import java.util.UUID
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map

internal fun likeEscape(query: String) = query.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")

private fun BookmarkEntity.toModel() = Bookmark(id, parentId, title, url, isFolder, position, favorite, createdAt, Tags.parse(tags))
private fun Bookmark.toEntity() = BookmarkEntity(id, parentId, title, url, isFolder, position, favorite, createdAt, Tags.format(Tags.clean(tags)))

class BookmarkRepository(
    private val databases: ProfileDatabases,
    private val activeProfile: StateFlow<String>,
) {
    private val dao: BookmarkDao get() = databases.dbFor(activeProfile.value).bookmarks()

    @OptIn(ExperimentalCoroutinesApi::class)
    val all: Flow<List<Bookmark>> = activeProfile
        .flatMapLatest { databases.dbFor(it).bookmarks().observeAll() }
        .map { list -> list.map { it.toModel() } }

    suspend fun snapshot(): List<Bookmark> = dao.all().map { it.toModel() }

    suspend fun find(url: String): Bookmark? = dao.byUrl(url)?.toModel()

    /** Follows whether [url] is bookmarked in the active profile. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun isBookmarked(url: String): Flow<Boolean> = activeProfile
        .flatMapLatest { databases.dbFor(it).bookmarks().observeUrl(url) }

    suspend fun add(title: String, url: String, parentId: String = BOOKMARK_ROOT, favorite: Boolean = false): Bookmark {
        val bookmark = Bookmark(UUID.randomUUID().toString(), parentId, title, url, false, dao.nextPosition(parentId), favorite, System.currentTimeMillis())
        dao.upsert(bookmark.toEntity())
        return bookmark
    }

    suspend fun addFolder(title: String, parentId: String = BOOKMARK_ROOT): Bookmark {
        val folder = Bookmark(UUID.randomUUID().toString(), parentId, title, null, true, dao.nextPosition(parentId), false, System.currentTimeMillis())
        dao.upsert(folder.toEntity())
        return folder
    }

    suspend fun save(bookmark: Bookmark) = dao.upsert(bookmark.toEntity())

    /** Moves a bookmark to another folder, placing it last. */
    suspend fun moveTo(id: String, parentId: String) {
        val item = dao.byId(id) ?: return
        if (id == parentId || isInside(parentId, id)) return
        dao.upsert(item.copy(parentId = parentId, position = dao.nextPosition(parentId)))
    }

    /** Swaps a bookmark with its neighbour within the same folder. */
    suspend fun shift(id: String, offset: Int) {
        val item = dao.byId(id) ?: return
        val siblings = dao.all().filter { it.parentId == item.parentId }.toMutableList()
        val from = siblings.indexOfFirst { it.id == id }
        val to = (from + offset).coerceIn(0, siblings.lastIndex)
        if (from == to) return
        siblings.add(to, siblings.removeAt(from))
        dao.insertAll(siblings.mapIndexed { index, entity -> entity.copy(position = index) })
    }

    private suspend fun isInside(candidate: String, folderId: String): Boolean {
        var current: String? = candidate
        while (current != null && current != BOOKMARK_ROOT) {
            if (current == folderId) return true
            current = dao.byId(current)?.parentId
        }
        return false
    }

    suspend fun delete(id: String) = dao.deleteTree(id)

    suspend fun search(query: String, limit: Int = 50): List<Bookmark> = dao.search(likeEscape(query), limit).map { it.toModel() }

    suspend fun replaceAll(bookmarks: List<Bookmark>) {
        dao.clear()
        dao.insertAll(bookmarks.map { it.toEntity() })
    }

    suspend fun insertAll(bookmarks: List<Bookmark>) = dao.insertAll(bookmarks.map { it.toEntity() })
}

class HistoryRepository(
    private val databases: ProfileDatabases,
    private val activeProfile: StateFlow<String>,
) {
    private val dao: HistoryDao get() = databases.dbFor(activeProfile.value).history()

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observe(query: String, limit: Int = 500): Flow<List<HistoryEntry>> = activeProfile
        .flatMapLatest { databases.dbFor(it).history().observe(likeEscape(query), limit) }
        .map { list -> list.map { HistoryEntry(it.id, it.url, it.title, it.visitedAt) } }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun frequent(limit: Int = 8): Flow<List<FrequentSite>> = activeProfile
        .flatMapLatest { databases.dbFor(it).history().observeFrequent(limit) }

    suspend fun suggest(query: String, limit: Int = 4): List<FrequentSite> = dao.suggest(likeEscape(query), limit)

    /** Records a visit; an immediate reload or redirect of the same URL is merged. */
    suspend fun record(url: String, title: String, now: Long = System.currentTimeMillis()) {
        if (!url.startsWith("http://") && !url.startsWith("https://")) return
        val latest = dao.latest()
        if (latest != null && latest.url == url && now - latest.visitedAt < MERGE_WINDOW_MS) {
            dao.touch(latest.id, title.ifBlank { latest.title }, now)
        } else {
            dao.insert(HistoryEntity(url = url, title = title, visitedAt = now))
        }
    }

    suspend fun updateTitle(url: String, title: String) {
        if (title.isNotBlank()) dao.updateTitle(url, title, System.currentTimeMillis() - 60_000)
    }

    suspend fun snapshot(limit: Int = 20_000): List<HistoryEntry> = dao.recent(limit).map { HistoryEntry(it.id, it.url, it.title, it.visitedAt) }

    suspend fun insertAll(entries: List<HistoryEntry>) = entries.forEach { dao.insert(HistoryEntity(url = it.url, title = it.title, visitedAt = it.visitedAt)) }

    /** Adds visits that aren't recorded yet; returns how many. */
    suspend fun merge(entries: List<HistoryEntry>): Int {
        val known = snapshot().mapTo(HashSet()) { it.url to it.visitedAt }
        val fresh = entries.filter { known.add(it.url to it.visitedAt) }
        insertAll(fresh)
        return fresh.size
    }

    suspend fun delete(id: Long) = dao.delete(id)
    suspend fun deleteSince(since: Long) = dao.deleteSince(since)
    suspend fun clear() = dao.clear()
    suspend fun count() = dao.count()

    private companion object {
        const val MERGE_WINDOW_MS = 30_000L
    }
}

private fun String?.toDecision(): PermissionDecision? = this?.let { name -> PermissionDecision.entries.firstOrNull { it.name == name } }

private fun SiteSettingsEntity.toModel() = SiteSettings(
    host, blockingEnabled, javaScript, blockThirdPartyCookies, popups, desktopMode, zoomPercent,
    camera.toDecision(), microphone.toDecision(), location.toDecision(), protectedMedia.toDecision(),
)

private fun SiteSettings.toEntity() = SiteSettingsEntity(
    host, blockingEnabled, javaScript, blockThirdPartyCookies, popups, desktopMode, zoomPercent,
    camera?.name, microphone?.name, location?.name, protectedMedia?.name,
)

class SiteSettingsRepository(
    private val databases: ProfileDatabases,
    private val activeProfile: StateFlow<String>,
) {
    private val dao: SiteSettingsDao get() = databases.dbFor(activeProfile.value).siteSettings()

    @OptIn(ExperimentalCoroutinesApi::class)
    val all: Flow<List<SiteSettings>> = activeProfile
        .flatMapLatest { databases.dbFor(it).siteSettings().observeAll() }
        .map { list -> list.map { it.toModel() } }

    /** Stores the override, or removes the row when nothing differs from the defaults. */
    suspend fun save(settings: SiteSettings) {
        if (settings.isDefault) dao.delete(settings.host) else dao.upsert(settings.toEntity())
    }

    suspend fun delete(host: String) = dao.delete(host)
    suspend fun clear() = dao.clear()
}

private fun DownloadEntity.toModel() = DownloadRecord(
    id, url, fileName, mimeType, totalBytes, receivedBytes,
    DownloadStatus.entries.firstOrNull { it.name == status } ?: DownloadStatus.FAILED,
    targetUri, userAgent, referrer, validator, createdAt, error,
)

private fun DownloadRecord.toEntity() = DownloadEntity(
    id, url, fileName, mimeType, totalBytes, receivedBytes, status.name, targetUri, userAgent, referrer, validator, createdAt, error,
)

class DownloadRepository(db: EvoDatabase) {
    private val dao = db.downloads()

    val all: Flow<List<DownloadRecord>> = dao.observeAll().map { list -> list.map { it.toModel() } }

    suspend fun byId(id: String): DownloadRecord? = dao.byId(id)?.toModel()
    suspend fun save(record: DownloadRecord) = dao.upsert(record.toEntity())
    suspend fun delete(id: String) = dao.delete(id)
    suspend fun clearFinished() = dao.clearFinished()
    suspend fun markInterrupted() = dao.markInterrupted()
}

class ArticleRepository(db: EvoDatabase) {
    private val dao = db.articles()

    val all: Flow<List<SavedArticle>> = dao.observeAll().map { list -> list.map { it.toModel() } }

    suspend fun byUrl(url: String): SavedArticle? = dao.byUrl(url)?.toModel()
    suspend fun byId(id: String): SavedArticle? = dao.byId(id)?.toModel()
    suspend fun save(article: SavedArticle) = dao.upsert(
        ArticleEntity(article.id, article.url, article.title, article.excerpt, article.fileName, article.savedAt, article.read),
    )

    suspend fun delete(id: String) = dao.delete(id)

    private fun ArticleEntity.toModel() = SavedArticle(id, url, title, excerpt, fileName, savedAt, read)
}

class StatsRepository(db: EvoDatabase) {
    private val dao = db.stats()

    val daily: Flow<List<DailyStats>> = dao.observeAll().map { list ->
        list.map { DailyStats(it.day, it.adsBlocked, it.trackersBlocked, it.httpsUpgrades) }
    }

    suspend fun add(day: Long, ads: Long, trackers: Long, upgrades: Long) {
        if (ads != 0L || trackers != 0L || upgrades != 0L) dao.add(day, ads, trackers, upgrades)
    }

    suspend fun clear() = dao.clear()
}
