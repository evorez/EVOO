package `in`.evorez.browser.design

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import `in`.evorez.browser.model.AccentColor
import `in`.evorez.browser.model.GlassSettings
import `in`.evorez.browser.model.ThemeId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class GlassStyleTest {
    private fun style(
        glass: GlassSettings = GlassSettings(),
        canBlur: Boolean = true,
        highContrast: Boolean = false,
        batterySaver: Boolean = false,
    ) = glassStyle(glass, canBlur, highContrast, batterySaver)

    @Test
    fun everyStepOfTransparencyShows() {
        for (canBlur in listOf(true, false)) {
            val fills = (0..100).map { style(GlassSettings(transparency = it), canBlur).fill }
            assertEquals(1f, fills.first(), 1e-6f)
            fills.zipWithNext { a, b -> assertTrue(b < a) }
            // Text over a page that isn't blurred needs a body to stand on.
            assertTrue(if (canBlur) fills.last() < 0.1f else fills.last() > 0.85f)
        }
    }

    /** At the top of the slider there is no body and no evening left: clear glass, rim only. */
    @Test
    fun fullyTransparentGlassIsClear() {
        val glass = style(GlassSettings(transparency = 100))
        assertEquals(0f, glass.fill, 1e-6f)
        assertEquals(0f, glass.tone, 1e-6f)
        assertEquals(1.2f, glass.saturation, 1e-6f)
        assertEquals(12.dp, glass.blur)
        assertTrue(glass.borderAlpha > style().borderAlpha)
        // The default keeps the full evening the labels were tuned for.
        assertEquals(1f, style().tone, 1e-6f)
        assertTrue(style().fill > 0.4f)
        assertTrue(style(GlassSettings(transparency = 80)).tone < 1f)
        assertTrue(style(GlassSettings(transparency = 80)).fill < style().fill)
    }

    /** Past 100% the pane itself fades: blur, border, saturation and rim all go. */
    @Test
    fun ghostModeFadesThePaneItselfAway() {
        val half = style(GlassSettings(transparency = 150))
        assertEquals(0f, half.fill, 1e-6f)
        assertEquals(1.1f, half.saturation, 1e-6f)
        assertEquals(6.dp, half.blur)
        assertEquals(0.15f, half.borderAlpha, 1e-6f)
        assertEquals(0f, half.tone, 1e-6f)
        assertEquals(0f, half.shadowAlpha, 1e-6f)
        assertEquals(0.5f, half.rim, 1e-6f)
        assertFalse(half.fadedOut)

        val gone = style(GlassSettings(transparency = 200))
        assertEquals(0f, gone.fill, 1e-6f)
        assertEquals(0.dp, gone.blur)
        assertEquals(1f, gone.saturation, 1e-6f)
        assertEquals(0f, gone.borderAlpha, 1e-6f)
        assertEquals(0f, gone.rim, 1e-6f)
        assertEquals(0f, gone.refraction, 1e-6f)
        assertEquals(0f, gone.shadowAlpha, 1e-6f)
        assertTrue(gone.fadedOut)
        assertTrue(gone.needsTextShadow)

        // The slider's range is the whole 0–200 now, ghosts included.
        assertEquals(0..200, GlassSettings.TRANSPARENCY)
        // Without blur processing the body stays (labels over a sharp page),
        // but the pane never calls itself faded out.
        val unblurred = style(GlassSettings(transparency = 200), canBlur = false)
        assertEquals(0.94f, unblurred.fill, 1e-6f)
        assertFalse(unblurred.fadedOut)
    }

    @Test
    fun solidIsNeitherBlurredNorSeeThrough() {
        for (glass in listOf(style(GlassSettings(solid = true, transparency = 100)), style(GlassSettings(transparency = 100), highContrast = true))) {
            assertEquals(1f, glass.fill, 1e-6f)
            assertEquals(1f, glass.sheetFill, 1e-6f)
            assertEquals(0.dp, glass.blur)
            assertEquals(0f, glass.refraction, 1e-6f)
            assertEquals(0f, glass.rim, 1e-6f)
            assertFalse(glass.samplesBackdrop)
        }
    }

    @Test
    fun theShadowCanBeTurnedOff() {
        assertTrue(style().shadowAlpha > 0f)
        assertTrue(style(GlassSettings(solid = true)).shadowAlpha > 0f)
        assertEquals(0f, style(GlassSettings(shadow = false)).shadowAlpha, 1e-6f)
    }

    @Test
    fun batterySaverAndOldAndroidSkipEffects() {
        for (glass in listOf(style(batterySaver = true), style(canBlur = false))) {
            assertFalse(glass.samplesBackdrop)
            assertEquals(0f, glass.refraction, 1e-6f)
        }
    }

    /** Glass over a page takes the page's side, whatever the theme; its labels must stay readable. */
    @Test
    fun glassCanTakeTheOtherSideOfTheTheme() {
        for (theme in ThemeId.entries) {
            for (systemDark in listOf(true, false)) {
                val colors = EvoPalette.colors(theme, AccentColor.GOLDEN, systemDark, highContrast = false)
                assertSame(colors, EvoPalette.side(colors, colors.isDark))
                val other = EvoPalette.side(colors, !colors.isDark)
                assertEquals(!colors.isDark, other.isDark)
                assertTrue(EvoPalette.contrast(other.text, other.glassTint) >= 7f)
                assertTrue(EvoPalette.contrast(other.accent, other.glassTint) >= 3f)
            }
        }
    }

    /** The darkest and the lightest page behind the default glass, after its tone is evened out. */
    @Test
    fun labelsStayReadableOverAnyPage() {
        val glass = style()
        val fill = glass.fill
        for (dark in listOf(true, false)) {
            val colors = EvoPalette.colors(ThemeId.LIQUID_GLASS, AccentColor.SAPPHIRE, dark, highContrast = false)
            for (page in listOf(0f, 1f)) {
                val behind = page * GlassTone.gain(dark, glass.tone) + GlassTone.lift(dark, glass.tone)
                val shown = colors.glassTint.red * fill + behind * (1f - fill)
                val contrast = EvoPalette.contrast(colors.text, Color(shown, shown, shown))
                assertTrue("$contrast to one, dark glass $dark over $page", contrast >= 4.5f)
            }
        }
    }
}
