package `in`.evorez.browser.data

import `in`.evorez.browser.model.BrowserSettings
import `in`.evorez.browser.model.CustomFilterList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
            // EVO2-10: Evo Shield defaults — baseline, EasyList (ads), EasyPrivacy.
            setOf("evo-baseline", "easylist", "easyprivacy"),
            SettingsStore.decode(text).enabledFilterLists,
        )
    }

    @Test
    fun upgradedInstallsGainEasyListOnceAndKeepLaterRemovals() {
        // Batch 2 device testing: installs saved before Evo Shield restored
        // ads carried only {evo-baseline, easyprivacy} in the stored JSON.
        // Serde defaults never apply to a field that is already stored, so
        // the upgrade silently kept running without EasyList (6/130 on an
        // adblock test site). The one-time migration adds it back — and a
        // later explicit removal (flag now set) is respected.
        val legacy = BrowserSettings(enabledFilterLists = setOf("evo-baseline", "easyprivacy"))
        assertTrue(legacy.filterListsV2.not())
        val legacyText = SettingsStore.json.encodeToString(BrowserSettings.serializer(), legacy)
        val migrated = SettingsStore.decodeOrNull(legacyText)!!
        assertEquals(setOf("evo-baseline", "easyprivacy", "easylist"), migrated.enabledFilterLists)
        assertTrue(migrated.filterListsV2)
        val removed = migrated.copy(enabledFilterLists = migrated.enabledFilterLists - "easylist")
        val removedText = SettingsStore.json.encodeToString(BrowserSettings.serializer(), removed)
        assertEquals(removed.enabledFilterLists, SettingsStore.decodeOrNull(removedText)!!.enabledFilterLists)
    }

    @Test
    fun validDocumentsDecodeAndMigrationsAreStable() {
        // EVO-11: a readable document decodes (with its one-time migrations)
        // and re-encoding that result is a fixed point.
        val text = SettingsStore.json.encodeToString(BrowserSettings.serializer(), BrowserSettings())
        val once = SettingsStore.decodeOrNull(text)
        assertNotNull(once)
        val twice = SettingsStore.decodeOrNull(SettingsStore.json.encodeToString(BrowserSettings.serializer(), once!!))
        assertEquals(once, twice)
    }

    @Test
    fun unreadableDocumentsAreDistinguishableFromMissingOnes() {
        // "Nothing saved" and "saved but corrupt" must not look the same:
        // only the corrupt case gets preserved before being overwritten.
        assertNull(SettingsStore.decodeOrNull(null))
        assertNull(SettingsStore.decodeOrNull(""))
        assertNull(SettingsStore.decodeOrNull("{not json"))
        assertNull(SettingsStore.decodeOrNull("[1,2,3]"))
    }

    @Test
    fun corruptDocumentsStillFallBackToDefaultsForReading() {
        assertEquals(BrowserSettings(), SettingsStore.decode(null))
        assertEquals(BrowserSettings(), SettingsStore.decode("{corrupt"))
        assertTrue(SettingsStore.decode("{corrupt").toolbarShortcutsV2.not())
    }
}
