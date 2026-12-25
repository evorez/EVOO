package `in`.evorez.browser.data

import android.content.Context
import `in`.evorez.browser.data.db.EvoDatabase

/**
 * One database file per profile, so histories, bookmarks and site settings are
 * physically separate. The built-in profile (empty id) keeps the original file
 * name, so an upgraded install keeps everything it already had.
 */
class ProfileDatabases(context: Context, private val defaultName: String = "evo.db") {
    private val app = context.applicationContext
    private val cache = mutableMapOf<String, EvoDatabase>()

    @Synchronized
    fun dbFor(profileId: String): EvoDatabase = cache.getOrPut(profileId) {
        EvoDatabase.create(app, nameFor(profileId))
    }

    /** Closes and removes a deleted profile's database. The built-in profile's file stays. */
    @Synchronized
    fun deleteFiles(profileId: String) {
        cache.remove(profileId)?.close()
        if (profileId.isNotEmpty()) app.deleteDatabase(nameFor(profileId))
    }

    private fun nameFor(profileId: String) = if (profileId.isEmpty()) defaultName else "evo-$profileId.db"
}
