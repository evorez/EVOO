package `in`.evorez.browser.data

import `in`.evorez.browser.model.BrowserSettings
import `in`.evorez.browser.model.CustomFilterList
import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsStoreTest {
    @Test
    fun catalogFilterListsSurviveARoundTrip() {
        // Regression: decode used to keep only the baseline and custom lists, so
        // toggling a catalog list on in Settings saved it, and the next read
        // stripped it again — the switch flipped straight back off.
        val saved = BrowserSettings(
            enabledFilterLists = setOf("evo-baseline", "easylist", "adguard-base"),
            customFilterLists = listOf(CustomFilterList("mine", "Mine", "https://example.com/list.txt")),
        ).copy(enabledFilterLists = setOf("evo-baseline", "easylist", "adguard-base", "mine"))
        val text = SettingsStore.json.encodeToString(BrowserSettings.serializer(), saved)
        assertEquals(saved.enabledFilterLists, SettingsStore.decode(text).enabledFilterLists)
    }

    @Test
    fun defaultsStayEnabled() {
        val text = SettingsStore.json.encodeToString(BrowserSettings.serializer(), BrowserSettings())
        assertEquals(
            setOf("evo-baseline", "easylist", "easyprivacy"),
            SettingsStore.decode(text).enabledFilterLists,
        )
    }
}
