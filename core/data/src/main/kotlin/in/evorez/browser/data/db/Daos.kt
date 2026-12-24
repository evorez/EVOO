package `in`.evorez.browser.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

data class FrequentSite(val url: String, val title: String, val visits: Int, val lastVisit: Long)

@Dao
interface BookmarkDao {
    @Query("SELECT * FROM bookmarks ORDER BY parentId, position, createdAt")
    fun observeAll(): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM bookmarks ORDER BY parentId, position, createdAt")
    suspend fun all(): List<BookmarkEntity>

    @Query("SELECT * FROM bookmarks WHERE id = :id")
    suspend fun byId(id: String): BookmarkEntity?

    @Query("SELECT * FROM bookmarks WHERE url = :url LIMIT 1")
    suspend fun byUrl(url: String): BookmarkEntity?

    @Query("SELECT EXISTS(SELECT 1 FROM bookmarks WHERE url = :url)")
    fun observeUrl(url: String): Flow<Boolean>

    @Query("SELECT COALESCE(MAX(position), -1) + 1 FROM bookmarks WHERE parentId = :parentId")
    suspend fun nextPosition(parentId: String): Int

    @Query("SELECT * FROM bookmarks WHERE (title LIKE '%' || :query || '%' ESCAPE '\\' OR url LIKE '%' || :query || '%' ESCAPE '\\' OR tags LIKE '%' || :query || '%' ESCAPE '\\') AND isFolder = 0 ORDER BY favorite DESC, title LIMIT :limit")
    suspend fun search(query: String, limit: Int): List<BookmarkEntity>

    @Upsert
    suspend fun upsert(entity: BookmarkEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entities: List<BookmarkEntity>)

    @Query("DELETE FROM bookmarks WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("SELECT id FROM bookmarks WHERE parentId = :parentId")
    suspend fun childIds(parentId: String): List<String>

    /** Deletes a bookmark or folder together with everything inside it. */
    @Transaction
    suspend fun deleteTree(id: String) {
        childIds(id).forEach { deleteTree(it) }
        deleteById(id)
    }

    @Query("DELETE FROM bookmarks")
    suspend fun clear()
}

@Dao
interface HistoryDao {
    @Insert
    suspend fun insert(entity: HistoryEntity)

    @Query("SELECT * FROM history ORDER BY visitedAt DESC LIMIT 1")
    suspend fun latest(): HistoryEntity?

    @Query("UPDATE history SET title = :title WHERE url = :url AND visitedAt >= :since")
    suspend fun updateTitle(url: String, title: String, since: Long)

    @Query("UPDATE history SET visitedAt = :visitedAt, title = :title WHERE id = :id")
    suspend fun touch(id: Long, title: String, visitedAt: Long)

    @Query("SELECT * FROM history WHERE title LIKE '%' || :query || '%' ESCAPE '\\' OR url LIKE '%' || :query || '%' ESCAPE '\\' ORDER BY visitedAt DESC LIMIT :limit")
    fun observe(query: String, limit: Int): Flow<List<HistoryEntity>>

    // With a single MAX(), SQLite takes the other columns from that row: the latest title.
    @Query("SELECT url, title, COUNT(*) AS visits, MAX(visitedAt) AS lastVisit FROM history WHERE url LIKE 'http%' AND (url LIKE '%' || :query || '%' ESCAPE '\\' OR title LIKE '%' || :query || '%' ESCAPE '\\') GROUP BY url ORDER BY visits DESC, lastVisit DESC LIMIT :limit")
    suspend fun suggest(query: String, limit: Int): List<FrequentSite>

    @Query("SELECT url, title, COUNT(*) AS visits, MAX(visitedAt) AS lastVisit FROM history WHERE url LIKE 'http%' GROUP BY url ORDER BY visits DESC, lastVisit DESC LIMIT :limit")
    fun observeFrequent(limit: Int): Flow<List<FrequentSite>>

    @Query("SELECT * FROM history ORDER BY visitedAt DESC LIMIT :limit")
    suspend fun recent(limit: Int): List<HistoryEntity>

    @Query("DELETE FROM history WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM history WHERE visitedAt >= :since")
    suspend fun deleteSince(since: Long)

    @Query("DELETE FROM history")
    suspend fun clear()

    @Query("SELECT COUNT(*) FROM history")
    suspend fun count(): Int
}

@Dao
interface SiteSettingsDao {
    @Query("SELECT * FROM site_settings ORDER BY host")
    fun observeAll(): Flow<List<SiteSettingsEntity>>

    @Upsert
    suspend fun upsert(entity: SiteSettingsEntity)

    @Query("DELETE FROM site_settings WHERE host = :host")
    suspend fun delete(host: String)

    @Query("DELETE FROM site_settings")
    suspend fun clear()
}

@Dao
interface DownloadDao {
    @Query("SELECT * FROM downloads ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE id = :id")
    suspend fun byId(id: String): DownloadEntity?

    @Upsert
    suspend fun upsert(entity: DownloadEntity)

    @Query("DELETE FROM downloads WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM downloads WHERE status != 'RUNNING' AND status != 'QUEUED'")
    suspend fun clearFinished()

    /** Downloads left running when the process died are resumable, not running. */
    @Query("UPDATE downloads SET status = 'PAUSED' WHERE status = 'RUNNING' OR status = 'QUEUED'")
    suspend fun markInterrupted()
}

@Dao
interface ArticleDao {
    @Query("SELECT * FROM articles ORDER BY savedAt DESC")
    fun observeAll(): Flow<List<ArticleEntity>>

    @Query("SELECT * FROM articles WHERE url = :url")
    suspend fun byUrl(url: String): ArticleEntity?

    @Query("SELECT * FROM articles WHERE id = :id")
    suspend fun byId(id: String): ArticleEntity?

    @Upsert
    suspend fun upsert(entity: ArticleEntity)

    @Query("DELETE FROM articles WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface StatsDao {
    // Not an SQL upsert: "ON CONFLICT DO UPDATE" needs SQLite 3.24 (API 30), minSdk is 26.
    @Query("INSERT OR IGNORE INTO stats(day, adsBlocked, trackersBlocked, httpsUpgrades) VALUES(:day, 0, 0, 0)")
    suspend fun ensureDay(day: Long)

    @Query("UPDATE stats SET adsBlocked = adsBlocked + :ads, trackersBlocked = trackersBlocked + :trackers, httpsUpgrades = httpsUpgrades + :upgrades WHERE day = :day")
    suspend fun increment(day: Long, ads: Long, trackers: Long, upgrades: Long)

    @Transaction
    suspend fun add(day: Long, ads: Long, trackers: Long, upgrades: Long) {
        ensureDay(day)
        increment(day, ads, trackers, upgrades)
    }

    @Query("SELECT * FROM stats ORDER BY day DESC")
    fun observeAll(): Flow<List<StatsEntity>>

    @Query("DELETE FROM stats")
    suspend fun clear()
}
