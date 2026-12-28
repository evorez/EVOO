package `in`.evorez.browser

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import `in`.evorez.browser.data.BookmarkRepository
import `in`.evorez.browser.data.db.EvoDatabase
import `in`.evorez.browser.data.ProfileDatabases
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** Databases made by earlier builds have to open with everything still in them. */
@RunWith(AndroidJUnit4::class)
class MigrationTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val name = "migration-test.db"

    @After
    fun tidy() {
        context.deleteDatabase(name)
    }

    @Test
    fun bookmarksSurviveGainingTags() = runBlocking {
        context.deleteDatabase(name)
        val file = context.getDatabasePath(name).apply { parentFile?.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            VERSION_1.forEach(db::execSQL)
            db.execSQL("INSERT INTO bookmarks VALUES('a', 'root', 'Tides', 'https://a.example/', 0, 0, 1, 5)")
            db.version = 1
        }
        val repository = BookmarkRepository(ProfileDatabases(context, name), MutableStateFlow(""))
        val old = repository.snapshot().single()
        assertEquals("Tides", old.title)
        assertEquals(emptyList<String>(), old.tags)
        repository.save(old.copy(tags = listOf("sea")))
        assertEquals(listOf("sea"), repository.search("sea").single().tags)
    }

    private companion object {
        /** As exported in core/data/schemas/.../1.json. */
        val VERSION_1 = listOf(
            "CREATE TABLE `bookmarks` (`id` TEXT NOT NULL, `parentId` TEXT NOT NULL, `title` TEXT NOT NULL, `url` TEXT, `isFolder` INTEGER NOT NULL, `position` INTEGER NOT NULL, `favorite` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, PRIMARY KEY(`id`))",
            "CREATE INDEX `index_bookmarks_parentId` ON `bookmarks` (`parentId`)",
            "CREATE INDEX `index_bookmarks_url` ON `bookmarks` (`url`)",
            "CREATE TABLE `history` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `url` TEXT NOT NULL, `title` TEXT NOT NULL, `visitedAt` INTEGER NOT NULL)",
            "CREATE INDEX `index_history_visitedAt` ON `history` (`visitedAt`)",
            "CREATE INDEX `index_history_url` ON `history` (`url`)",
            "CREATE TABLE `site_settings` (`host` TEXT NOT NULL, `blockingEnabled` INTEGER, `javaScript` INTEGER, `blockThirdPartyCookies` INTEGER, `popups` INTEGER, `desktopMode` INTEGER, `zoomPercent` INTEGER, `camera` TEXT, `microphone` TEXT, `location` TEXT, `protectedMedia` TEXT, PRIMARY KEY(`host`))",
            "CREATE TABLE `downloads` (`id` TEXT NOT NULL, `url` TEXT NOT NULL, `fileName` TEXT NOT NULL, `mimeType` TEXT NOT NULL, `totalBytes` INTEGER NOT NULL, `receivedBytes` INTEGER NOT NULL, `status` TEXT NOT NULL, `targetUri` TEXT, `userAgent` TEXT NOT NULL, `referrer` TEXT, `validator` TEXT, `createdAt` INTEGER NOT NULL, `error` TEXT, PRIMARY KEY(`id`))",
            "CREATE INDEX `index_downloads_createdAt` ON `downloads` (`createdAt`)",
            "CREATE TABLE `articles` (`id` TEXT NOT NULL, `url` TEXT NOT NULL, `title` TEXT NOT NULL, `excerpt` TEXT NOT NULL, `fileName` TEXT NOT NULL, `savedAt` INTEGER NOT NULL, `read` INTEGER NOT NULL, PRIMARY KEY(`id`))",
            "CREATE UNIQUE INDEX `index_articles_url` ON `articles` (`url`)",
            "CREATE TABLE `stats` (`day` INTEGER NOT NULL, `adsBlocked` INTEGER NOT NULL, `trackersBlocked` INTEGER NOT NULL, `httpsUpgrades` INTEGER NOT NULL, PRIMARY KEY(`day`))",
        )
    }
}
