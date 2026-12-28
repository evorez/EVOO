package `in`.evorez.browser.model

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * Persistence guarantees the settings UI relies on (EVO-09, EVO-11): what the
 * user hides on the start page stays hidden across restarts, and a saved
 * free-floating address bar docks to the bottom instead of staying adrift.
 */
class SettingsPersistenceTest {
    /** As SettingsStore reads and writes settings. */
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        encodeDefaults = true
    }

    private fun roundTrip(settings: BrowserSettings): BrowserSettings =
        json.decodeFromString(BrowserSettings.serializer(), json.encodeToString(BrowserSettings.serializer(), settings))

    @Test
    fun hiddenHomeSectionsSurviveTheRoundTrip() {
        val saved = roundTrip(
            BrowserSettings().copy(
                hiddenHomeSections = setOf(HomeSection.SEARCH, HomeSection.FAVORITES, HomeSection.FREQUENT),
                homeSections = listOf(HomeSection.GREETING, HomeSection.FAVORITES, HomeSection.SHORTCUTS),
            ),
        )
        assertEquals(
            setOf(HomeSection.SEARCH, HomeSection.FAVORITES, HomeSection.FREQUENT),
            saved.hiddenHomeSections,
        )
        assertEquals(
            listOf(HomeSection.GREETING, HomeSection.FAVORITES, HomeSection.SHORTCUTS),
            saved.homeSections,
        )
    }

    @Test
    fun aSavedFreeAddressBarSanitizesToTheBottom() {
        val free = AddressBarSettings(position = PillPosition.FREE, freeX = 200, freeY = 300)
        val sanitized = free.sanitized()
        assertEquals(PillPosition.BOTTOM, sanitized.position)
        assertFalse(sanitized.isFree)
    }

    @Test
    fun topAndBottomPositionsAreKeptAsSaved() {
        assertEquals(PillPosition.TOP, AddressBarSettings(position = PillPosition.TOP).sanitized().position)
        assertEquals(PillPosition.BOTTOM, AddressBarSettings(position = PillPosition.BOTTOM).sanitized().position)
    }
}
