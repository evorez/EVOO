package `in`.evorez.browser.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        BookmarkEntity::class,
        HistoryEntity::class,
        SiteSettingsEntity::class,
        DownloadEntity::class,
        ArticleEntity::class,
        StatsEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
abstract class EvoDatabase : RoomDatabase() {
    abstract fun bookmarks(): BookmarkDao
    abstract fun history(): HistoryDao
    abstract fun siteSettings(): SiteSettingsDao
    abstract fun downloads(): DownloadDao
    abstract fun articles(): ArticleDao
    abstract fun stats(): StatsDao

    companion object {
        fun create(context: Context, name: String = "evo.db"): EvoDatabase =
            Room.databaseBuilder(context.applicationContext, EvoDatabase::class.java, name)
                .addMigrations(BOOKMARK_TAGS)
                .build()

        private val BOOKMARK_TAGS = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE bookmarks ADD COLUMN tags TEXT NOT NULL DEFAULT ''")
            }
        }
    }
}
