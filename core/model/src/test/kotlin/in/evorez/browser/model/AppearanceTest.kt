package `in`.evorez.browser.model

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppearanceTest {
    /** As SettingsStore and backups read settings. */
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        encodeDefaults = true
    }

    private fun decode(text: String) = json.decodeFromString(BrowserSettings.serializer(), text)

    @Test
    fun settingsFromBeforeTheOneToolbarStillLoad() {
        val settings = decode(
            """{"glass":{"transparency":72,"blur":true,"blurRadius":8,"tint":"ROSE"},"motion":null,"handMode":"LEFT",
               "toolbar":{"style":"SPLIT","position":"TOP"},"doubleTapAction":"READER","userPresets":[{"id":"1"}]}""",
        )
        assertEquals(GlassSettings(transparency = 72), settings.glass)
        assertEquals(MotionSettings(), settings.motion)
        assertEquals(BrowserSettings(), decode("""{"glass":null,"toolbarLayout":"TOP_BAR","glassOpacity":0.9}"""))
    }

    @Test
    fun savedChoicesSurviveARoundTrip() {
        val saved = BrowserSettings(minimizeToolbar = false)
            .withGlass { it.copy(solid = true, transparency = 100, shadow = false) }
            .withMotion { it.copy(stiffness = 900) }
        val restored = decode(json.encodeToString(BrowserSettings.serializer(), saved))
        assertEquals(saved, restored)
        assertTrue(restored.glass.solid)
        assertFalse(restored.minimizeToolbar)
    }

    @Test
    fun valuesOutOfRangeAreClamped() {
        val settings = BrowserSettings().withGlass { it.copy(transparency = 300) }.withMotion { it.copy(damping = 0) }
        // The slider tops out at 200% (Ghost Mode), so 300 clamps there.
        assertEquals(200, settings.glass.transparency)
        assertEquals(MotionRanges.damping.first, settings.motion.damping)
    }
}
