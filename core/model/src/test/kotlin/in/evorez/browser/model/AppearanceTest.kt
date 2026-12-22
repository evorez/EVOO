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
               "cornerRadiusDp":14.0,"toolbarLayout":"IMMERSIVE"}""",
        )
        assertNull(settings.savedGlass)
        assertEquals(10, settings.glass.transparency)
        assertEquals(10, settings.glass.blurRadius)
        assertEquals(20, settings.glass.refraction)
        assertFalse(settings.glass.blur)
        assertEquals(50, settings.glass.rounding)
        assertTrue(settings.toolbar.hideWhenScrolling)
    }

    @Test
    fun untouchedPreviewOneValuesGetTheNewDefaults() {
        val settings = decode("""{"glassOpacity":0.62,"glassBlurDp":22.0,"glassRefraction":0.5,"cornerRadiusDp":28.0}""")
        assertEquals(GlassSettings(), settings.glass)
        assertFalse(settings.toolbar.hideWhenScrolling)
    }

    @Test
    fun previewOneLayoutsKeepTheirShapeAndEdge() {
        fun toolbar(layout: String) = decode("""{"toolbarLayout":"$layout"}""").toolbar
        assertEquals(ToolbarStyle.BAR to PillPosition.TOP, toolbar("TOP_BAR").let { it.style to it.position })
        assertEquals(ToolbarStyle.BAR to PillPosition.BOTTOM, toolbar("BOTTOM_BAR").let { it.style to it.position })
        assertEquals(ToolbarStyle.EXPANDED, toolbar("EXPANDED").style)
        assertEquals(ToolbarStyle.SPLIT, toolbar("SPLIT").style)
        assertEquals(ToolbarSettings(), toolbar("COMPACT_PILL"))
    }

    @Test
    fun savedChoicesSurviveARoundTripAndWinOverOldValues() {
        val saved = decode("""{"glassOpacity":0.9}""")
            .withGlass { it.copy(transparency = 100, blur = false) }
            .withToolbar { it.copy(position = PillPosition.TOP, height = 70) }
            .withMotion { it.copy(stiffness = 900) }
        val restored = decode(json.encodeToString(BrowserSettings.serializer(), saved))
        assertEquals(100, restored.glass.transparency)
        assertEquals(PillPosition.TOP, restored.toolbar.position)
        assertEquals(70, restored.toolbar.height)
        assertEquals(900, restored.motion.stiffness)
        assertEquals(saved, restored)
    }

    @Test
    fun valuesOutOfRangeAreClamped() {
        val settings = BrowserSettings()
            .withGlass { it.copy(transparency = 300, brightness = -90, rounding = -1) }
            .withToolbar { it.copy(height = 500, iconSize = 1) }
            .withMotion { it.copy(damping = 0) }
        assertEquals(100, settings.glass.transparency)
        assertEquals(-50, settings.glass.brightness)
        assertEquals(0, settings.glass.rounding)
        assertEquals(ToolbarRanges.height.last, settings.toolbar.height)
        assertEquals(ToolbarRanges.iconSize.first, settings.toolbar.iconSize)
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
        val preset = LookPreset("1", "Mine", GlassSettings(transparency = 77), ToolbarSettings(height = 64), MotionSettings(stiffness = 1000))
        val settings = BrowserSettings().withPreset(preset)
        assertEquals(77, settings.glass.transparency)
        assertEquals(64, settings.toolbar.height)
        assertEquals(1000, settings.motion.stiffness)
    }
}
