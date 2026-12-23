package `in`.evorez.browser.design

import androidx.compose.ui.graphics.Color
import `in`.evorez.browser.model.AccentColor
import `in`.evorez.browser.model.ThemeId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Any colour can be chosen as the accent, including ones that would vanish into the theme. */
class CustomAccentTest {
    private fun themed(theme: ThemeId, accent: Color) = with(EvoPalette) {
        colors(theme, AccentColor.SAPPHIRE, systemDark = false, highContrast = false).withAccent(accent)
    }

    @Test
    fun aLegibleColourIsUsedAsItIs() {
        assertEquals(Color(0xFF2560D8), themed(ThemeId.PORCELAIN, Color(0xFF2560D8)).accent)
        assertEquals(Color(0xFF82AAFF), themed(ThemeId.OBSIDIAN, Color(0xFF82AAFF)).accent)
    }

    @Test
    fun everyColourStaysVisibleInEveryTheme() {
        for (theme in ThemeId.entries) {
            for (accent in listOf(Color.White, Color.Black, Color.Yellow, Color(0xFF000080), Color(0xFF808080))) {
                val colors = themed(theme, accent)
                assertTrue("$accent on $theme", EvoPalette.contrast(colors.accent, colors.background) >= 3f)
                assertTrue("Text on $accent in $theme", EvoPalette.contrast(colors.accent, colors.onAccent) >= 4f)
            }
        }
    }
}
