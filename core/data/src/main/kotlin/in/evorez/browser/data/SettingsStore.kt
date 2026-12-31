package `in`.evorez.browser.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import `in`.evorez.browser.model.BrowserSettings
import `in`.evorez.browser.model.PillPosition
import `in`.evorez.browser.model.NEW_TOOLBAR_SHORTCUTS
import `in`.evorez.browser.model.ToolbarShortcut
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "evo_settings")

/** Settings persisted as one versionable JSON document in Preferences DataStore. */
class SettingsStore(context: Context) {
    private val store = context.applicationContext.settingsDataStore
    private val key = stringPreferencesKey("settings_json")

    /** Where an unreadable saved document is preserved before being overwritten (EVO-11). */
    private val backupKey = stringPreferencesKey("settings_json_corrupt_backup")

    val settings: Flow<BrowserSettings> = store.data
        .catch { if (it is IOException) emit(androidx.datastore.preferences.core.emptyPreferences()) else throw it }
        .map { decode(it[key]) }
        .distinctUntilChanged()

    suspend fun current(): BrowserSettings = settings.first()

    suspend fun update(transform: (BrowserSettings) -> BrowserSettings) {
        store.edit { preferences ->
            // EVO-11: never silently destroy an unreadable saved document.
            // Preserve it once under the backup key before this save
            // overwrites it, so corrupt settings stay recoverable instead
            // of vanishing into defaults without a trace.
            val raw = preferences[key]
            if (raw != null && preferences[backupKey] == null && decodeOrNull(raw) == null) {
                preferences[backupKey] = raw
            }
            val updated = transform(decode(raw))
            preferences[key] = json.encodeToString(BrowserSettings.serializer(), updated)
        }
    }

    companion object {
        /** Unknown keys and removed enum values fall back to defaults instead of failing. */
        val json = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
            encodeDefaults = true
        }

        fun decode(text: String?): BrowserSettings = decodeOrNull(text) ?: BrowserSettings()

        /**
         * The migrated settings in [text], or null when nothing is saved or
         * the saved document cannot be read. Keeping the two apart lets the
         * store preserve a corrupt document instead of overwriting it (EVO-11).
         */
        fun decodeOrNull(text: String?): BrowserSettings? {
            if (text == null) return null
            val decoded = runCatching { json.decodeFromString(BrowserSettings.serializer(), text) }.getOrNull()
                ?: return null
            // Enabled filter lists are kept as saved: the catalog lists live in the
            // blocker module, which this store cannot see, and filtering here would
            // strip them on every read (toggles in Settings flipped straight back
            // off). Ids of retired lists are harmless — compiling and downloading
            // only ever look up catalog and custom lists.
            val cleaned = decoded
            // Installs saved before the fuller Toolbar menu never chose its new entries;
            // show them once, keeping the choices they already made. Persisted on next save.
            var result = cleaned
            if (!result.toolbarShortcutsV2) {
                result = result.copy(
                    toolbarShortcuts = result.toolbarShortcuts + NEW_TOOLBAR_SHORTCUTS,
                    toolbarShortcutsV2 = true,
                )
            }
            if (!result.toolbarShortcutsV3) {
                result = result.copy(
                    toolbarShortcuts = result.toolbarShortcuts + ToolbarShortcut.FULLSCREEN,
                    toolbarShortcutsV3 = true,
                )
            }
            // EVO-09: free address-bar positioning is gone; dock installs
            // saved with the bar floating mid-screen at the bottom. The
            // normalized value persists on the next save.
            result.savedAddressBar?.takeIf { it.position == PillPosition.FREE }?.let { saved ->
                result = result.copy(savedAddressBar = saved.copy(position = PillPosition.BOTTOM))
            }
            if (!result.toolbarShortcutsV4) {
                result = result.copy(
                    toolbarShortcuts = result.toolbarShortcuts + ToolbarShortcut.SPLIT_VIEW,
                    toolbarShortcutsV4 = true,
                )
            }
            if (!result.toolbarShortcutsV5) {
                result = result.copy(
                    toolbarShortcuts = result.toolbarShortcuts + ToolbarShortcut.HIGH_CONTRAST,
                    toolbarShortcutsV5 = true,
                )
            }
            // Repair (Batch 2 device testing): installs saved under FIX-08
            // carried {evo-baseline, easyprivacy} in enabledFilterLists, and
            // serde defaults never apply to a field that is already stored —
            // so upgraded installs silently kept running without EasyList
            // (ads) after Evo Shield restored it. Add it once; the user can
            // turn it off again in Evo Shield settings.
            if (!result.toolbarShortcutsV6) {
                result = result.copy(
                    toolbarShortcuts = result.toolbarShortcuts + ToolbarShortcut.LITE_MODE,
                    toolbarShortcutsV6 = true,
                )
            }
            if (!result.filterListsV2) {
                result = result.copy(
                    enabledFilterLists = result.enabledFilterLists + "easylist",
                    filterListsV2 = true,
                )
            }
            return result
        }
    }
}
