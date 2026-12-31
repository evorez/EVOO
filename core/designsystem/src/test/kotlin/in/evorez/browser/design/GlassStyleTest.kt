package `in`.evorez.browser.design

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import `in`.evorez.browser.model.GlassPreset
import `in`.evorez.browser.model.GlassSettings
import `in`.evorez.browser.model.GlassTint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every control on the appearance page has to reach the drawn material. */
class GlassStyleTest {
    private fun style(
        glass: GlassSettings = GlassSettings(),
        dark: Boolean = false,
        canBlur: Boolean = true,
        highContrast: Boolean = false,
        batterySaver: Boolean = false,
        liteMode: Boolean = false,
    ) = glassStyle(glass, Color.Blue, dark, canBlur, highContrast, batterySaver, liteMode)

    @Test
    fun transparencyUsesItsWholeRange() {
        assertEquals(1f, style(GlassSettings(transparency = 0)).fill, 1e-6f)
        assertEquals(0f, style(GlassSettings(transparency = 100)).fill, 1e-6f)
        // Turning blur off is the user's choice, so transparency stays as chosen.
        assertEquals(0f, style(GlassSettings(transparency = 100, blur = false)).fill, 1e-6f)
    }

    @Test
    fun withoutBlurSupportTransparencyStillMovesAtEveryStep() {
        val fills = (0..100).map { style(GlassSettings(transparency = it), canBlur = false).fill }
        assertEquals(1f, fills.first(), 1e-6f)
        assertEquals(0.4f, fills.last(), 1e-6f)
        fills.zipWithNext { a, b -> assertTrue(b < a) }
        assertEquals(0.dp, style(canBlur = false).blur)
        assertFalse(style(canBlur = false).samplesBackdrop)
    }

    @Test
    fun blurSaturationAndRefractionReachTheBackdrop() {
        val style = style(GlassSettings(blurRadius = 40, saturation = 200, refraction = 100))
        assertEquals(40.dp, style.blur)
        assertEquals(2f, style.saturation, 1e-6f)
        assertEquals(1f, style.refraction, 1e-6f)
        assertTrue(style.samplesBackdrop)
        val off = style(GlassSettings(blur = false, saturation = 100, refraction = 0))
        assertEquals(0.dp, off.blur)
        assertFalse(off.samplesBackdrop)
        // Recolouring alone still needs the picture behind the glass.
        assertTrue(style(GlassSettings(blur = false, saturation = 0, refraction = 0)).samplesBackdrop)
    }

    @Test
    fun tintBrightnessEdgesAndShadowFollowTheirSliders() {
        val style = style(
            GlassSettings(
                tint = GlassTint.ROSE, tintStrength = 100, brightness = -50, edgeHighlight = 0, borderWidth = 30,
                borderOpacity = 100, specular = 0, shadowStrength = 0, shadowSize = 48, shadowOffset = 24, rounding = 0,
            ),
        )
        assertEquals(glassTintColor(GlassTint.ROSE, Color.Blue, false), style.tint)
        assertTrue(style.tintAlpha > 0.5f)
        assertEquals(-0.5f, style.brightness, 1e-6f)
        assertEquals(0f, style.highlight, 1e-6f)
        assertEquals(3.dp, style.borderWidth)
        assertEquals(1f, style.borderAlpha, 1e-6f)
        assertEquals(0f, style.specular, 1e-6f)
        assertEquals(0f, style.shadowAlpha, 1e-6f)
        assertEquals(48.dp, style.shadowRadius)
        assertEquals(24.dp, style.shadowOffset)
        assertEquals(0.dp, style.corner(28.dp))
        assertEquals(Color.Blue, glassTintColor(GlassTint.ACCENT, Color.Blue, true))
    }

    @Test
    fun highContrastIsSolidAndBatterySaverSkipsEffects() {
        val contrast = style(GlassSettings(transparency = 100), highContrast = true)
        assertEquals(1f, contrast.fill, 1e-6f)
        assertEquals(0.dp, contrast.blur)
        assertTrue(contrast.borderAlpha >= 0.5f)
        assertEquals(0f, contrast.tintAlpha, 1e-6f)
        val saver = style(batterySaver = true)
        assertEquals(0.dp, saver.blur)
        assertEquals(0f, saver.refraction, 1e-6f)
        assertEquals(0f, saver.specular, 1e-6f)
    }

    @Test
    fun liteModeProcessesNothingAndHighContrastStaysIndependent() {
        // Batch 3: all four combinations, from a maximally glassy preset.
        val glassy = GlassSettings(
            transparency = 70, blur = true, blurRadius = 40, saturation = 180,
            refraction = 80, brightness = 30, tintStrength = 80,
            edgeHighlight = 90, specular = 100, shadowStrength = 90,
        )
        // Lite ON, HC OFF: opaque, zero processing, no decorative lighting.
        val lite = style(glassy, liteMode = true)
        assertEquals(1f, lite.fill, 1e-6f)
        assertEquals(0.dp, lite.blur)
        assertEquals(1f, lite.saturation, 1e-6f)
        assertEquals(0f, lite.refraction, 1e-6f)
        assertEquals(0f, lite.specular, 1e-6f)
        assertEquals(0f, lite.highlight, 1e-6f)
        assertEquals(0f, lite.shadowAlpha, 1e-6f)
        assertEquals(0f, lite.tintAlpha, 1e-6f)
        assertEquals(0f, lite.brightness, 1e-6f)
        assertFalse(lite.samplesBackdrop)
        // HC ON, Lite OFF: solid too, but its lit edge and strong border remain.
        val contrast = style(glassy, highContrast = true)
        assertEquals(1f, contrast.fill, 1e-6f)
        assertEquals(0.dp, contrast.blur)
        assertEquals(0f, contrast.specular, 1e-6f)
        assertEquals(0.9f, contrast.highlight, 1e-6f)
        assertTrue(contrast.borderAlpha >= 0.5f)
        assertFalse(contrast.samplesBackdrop)
        // Both ON: still solid and unprocessed (independence, not interaction).
        val both = style(glassy, highContrast = true, liteMode = true)
        assertEquals(1f, both.fill, 1e-6f)
        assertEquals(0f, both.highlight, 1e-6f)
        assertFalse(both.samplesBackdrop)
        // Both OFF: the saved glass resolves exactly as chosen...
        val plain = style(glassy)
        assertEquals(0.3f, plain.fill, 1e-6f)
        assertEquals(40.dp, plain.blur)
        assertTrue(plain.samplesBackdrop)
        // ...so turning Lite back off restores it bit-for-bit.
        assertEquals(plain, style(glassy, liteMode = false))
    }

    @Test
    fun presetsLookDifferent() {
        val styles = GlassPreset.entries.map { style(it.glass) }
        assertEquals(styles.size, styles.distinct().size)
    }
}
