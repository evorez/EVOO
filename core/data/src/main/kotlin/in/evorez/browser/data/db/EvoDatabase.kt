package `in`.evorez.browser.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        BookmarkEntity::class,
        HistoryEntity::class,
        SiteSettingsEntity::class,
        DownloadEntity::class,
        ArticleEntity::class,
        StatsEntity::class,
    ],
    version = 1,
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
        fun create(context: Context): EvoDatabase =
            Room.databaseBuilder(context.applicationContext, EvoDatabase::class.java, "evo.db").build()
    }
}
