package `in`.evorez.browser.model

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
    fun valuesChangedInPreviewOneCarryOver() {
        val settings = decode(
            """{"glassOpacity":0.9,"glassBlurDp":10.0,"glassRefraction":0.2,"blurQuality":"OFF",
               "cornerRadiusDp":14.0,"addressBarLayout":"IMMERSIVE"}""",
        )
        assertNull(settings.savedGlass)
        assertEquals(10, settings.glass.transparency)
        assertEquals(10, settings.glass.blurRadius)
        assertEquals(20, settings.glass.refraction)
        assertFalse(settings.glass.blur)
        assertEquals(50, settings.glass.rounding)
        assertTrue(settings.addressBar.hideWhenScrolling)
    }

    @Test
    fun untouchedPreviewOneValuesGetTheNewDefaults() {
        val settings = decode("""{"glassOpacity":0.62,"glassBlurDp":22.0,"glassRefraction":0.5,"cornerRadiusDp":28.0}""")
        assertEquals(GlassSettings(), settings.glass)
        assertFalse(settings.addressBar.hideWhenScrolling)
    }

    @Test
    fun previewOneLayoutsKeepTheirShapeAndEdge() {
        fun addressBar(layout: String) = decode("""{"addressBarLayout":"$layout"}""").addressBar
        assertEquals(AddressBarStyle.BAR to PillPosition.TOP, addressBar("TOP_BAR").let { it.style to it.position })
        assertEquals(AddressBarStyle.BAR to PillPosition.BOTTOM, addressBar("BOTTOM_BAR").let { it.style to it.position })
        assertEquals(AddressBarStyle.EXPANDED, addressBar("EXPANDED").style)
        assertEquals(AddressBarStyle.SPLIT, addressBar("SPLIT").style)
        assertEquals(AddressBarSettings(), addressBar("COMPACT_PILL"))
    }

    @Test
    fun savedChoicesSurviveARoundTripAndWinOverOldValues() {
        val saved = decode("""{"glassOpacity":0.9}""")
            .withGlass { it.copy(transparency = 100, blur = false) }
            .withAddressBar { it.copy(position = PillPosition.TOP, height = 70) }
            .withMotion { it.copy(stiffness = 900) }
        val restored = decode(json.encodeToString(BrowserSettings.serializer(), saved))
        assertEquals(100, restored.glass.transparency)
        assertEquals(PillPosition.TOP, restored.addressBar.position)
        assertEquals(70, restored.addressBar.height)
        assertEquals(900, restored.motion.stiffness)
        assertEquals(saved, restored)
    }

    @Test
    fun valuesOutOfRangeAreClamped() {
        val settings = BrowserSettings()
            .withGlass { it.copy(transparency = 300, brightness = -90, rounding = -1) }
            .withAddressBar { it.copy(height = 500, iconSize = 1) }
            .withMotion { it.copy(damping = 0) }
        assertEquals(100, settings.glass.transparency)
        assertEquals(-50, settings.glass.brightness)
        assertEquals(0, settings.glass.rounding)
        assertEquals(AddressBarRanges.height.last, settings.addressBar.height)
        assertEquals(AddressBarRanges.iconSize.first, settings.addressBar.iconSize)
        assertEquals(MotionRanges.damping.first, settings.motion.damping)
    }

    @Test
    fun everyBuiltInPresetIsDistinctAndInRange() {
        assertEquals(GlassPreset.entries.size, GlassPreset.entries.map { it.glass }.distinct().size)
        for (preset in GlassPreset.entries) assertEquals(preset.glass, preset.glass.sanitized())
        assertEquals(GlassSettings(), GlassPreset.FROSTED.glass)
    }

    @Test
    fun aUserPresetAppliesEverythingItSaved() {
        val preset = LookPreset("1", "Mine", GlassSettings(transparency = 77), AddressBarSettings(height = 64), MotionSettings(stiffness = 1000))
        val settings = BrowserSettings().withPreset(preset)
        assertEquals(77, settings.glass.transparency)
        assertEquals(64, settings.addressBar.height)
        assertEquals(1000, settings.motion.stiffness)
    }
}
