package `in`.evorez.browser.design

import android.os.Build
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import `in`.evorez.browser.model.AccentColor
import `in`.evorez.browser.model.ThemeId

@Immutable
data class EvoColors(
    val isDark: Boolean,
    val background: Color,
    val surface: Color,
    val surfaceRaised: Color,
    val text: Color,
    val textMuted: Color,
    val accent: Color,
    val onAccent: Color,
    val outline: Color,
    val glassTint: Color,
    val glassHighlight: Color,
    val danger: Color,
    val success: Color,
    val warning: Color,
    val privateAccent: Color,
)

object EvoPalette {
    fun accent(accent: AccentColor, dark: Boolean): Color = when (accent) {
        AccentColor.SAPPHIRE -> if (dark) Color(0xFF82AAFF) else Color(0xFF2560D8)
        AccentColor.AMETHYST -> if (dark) Color(0xFFBBA0FF) else Color(0xFF6E45C9)
        AccentColor.CRIMSON -> if (dark) Color(0xFFFF8A96) else Color(0xFFC02C42)
        AccentColor.EMERALD -> if (dark) Color(0xFF5CD6A9) else Color(0xFF0D7A52)
        AccentColor.GOLDEN -> if (dark) Color(0xFFE8C36B) else Color(0xFF8E6508)
    }

    /** [color], moved towards the text's side until it stands out from [background]. */
    internal fun readable(color: Color, background: Color): Color {
        val towards = if (background.luminance() < 0.5f) Color.White else Color.Black
        var result = color
        var step = 0f
        while (contrast(result, background) < MIN_CONTRAST && step < 1f) {
            step += 0.05f
            result = lerp(color, towards, step)
        }
        return result
    }

    internal fun contrast(a: Color, b: Color): Float {
        val (dark, light) = listOf(a.luminance(), b.luminance()).sorted()
        return (light + 0.05f) / (dark + 0.05f)
    }

    /** Large text and controls need three to one. */
    private const val MIN_CONTRAST = 3f
    private val INK = Color(0xFF0B0C0F)

    /** These colours with an accent of the user's own, kept legible on them. */
    fun EvoColors.withAccent(chosen: Color): EvoColors {
        val accent = readable(chosen, background)
        return copy(
            accent = accent,
            onAccent = if (contrast(accent, INK) > contrast(accent, Color.White)) INK else Color.White,
            glassTint = lerp(surface, accent, if (isDark) 0.04f else 0.02f),
        )
    }

    private fun base(
        dark: Boolean,
        background: Long,
        surface: Long,
        raised: Long,
        text: Long,
        muted: Long,
        accent: Color,
    ) = EvoColors(
        isDark = dark,
        background = Color(background),
        surface = Color(surface),
        surfaceRaised = Color(raised),
        text = Color(text),
        textMuted = Color(muted),
        accent = accent,
        onAccent = if (dark) Color(0xFF0B0C0F) else Color.White,
        outline = Color(text).copy(alpha = if (dark) 0.12f else 0.10f),
        glassTint = lerp(Color(surface), accent, if (dark) 0.04f else 0.02f),
        glassHighlight = Color.White.copy(alpha = if (dark) 0.22f else 0.75f),
        danger = if (dark) Color(0xFFFF8A80) else Color(0xFFB3261E),
        success = if (dark) Color(0xFF6FD39A) else Color(0xFF1B7F4B),
        warning = if (dark) Color(0xFFF2C063) else Color(0xFF946200),
        privateAccent = if (dark) Color(0xFFB9A3FF) else Color(0xFF5B3FB3),
    )

    fun colors(theme: ThemeId, accentColor: AccentColor, systemDark: Boolean, highContrast: Boolean): EvoColors {
        val dark = when (theme) {
            ThemeId.OBSIDIAN, ThemeId.MIDNIGHT -> true
            ThemeId.PORCELAIN -> false
            ThemeId.LIQUID_GLASS, ThemeId.SYSTEM -> systemDark
        }
        val accent = accent(accentColor, dark)
        val colors = when (theme) {
            ThemeId.OBSIDIAN -> base(true, 0xFF000000, 0xFF0C0C0E, 0xFF16161A, 0xFFEDEDF0, 0xFF8E8E96, accent)
            ThemeId.MIDNIGHT -> base(true, 0xFF0A0F1F, 0xFF121A30, 0xFF1B2540, 0xFFE4E9F7, 0xFF8E9AB9, accent)
            ThemeId.PORCELAIN -> base(false, 0xFFF6F3EE, 0xFFFFFCF7, 0xFFFFFFFF, 0xFF1D1B17, 0xFF6F6A61, accent)
            ThemeId.LIQUID_GLASS, ThemeId.SYSTEM ->
                if (dark) base(true, 0xFF0E1013, 0xFF181B20, 0xFF21252C, 0xFFECEEF2, 0xFF949AA4, accent)
                else base(false, 0xFFF1F2F4, 0xFFFAFBFC, 0xFFFFFFFF, 0xFF121316, 0xFF666A73, accent)
        }
        return if (highContrast) {
            colors.copy(
                text = if (dark) Color.White else Color.Black,
                textMuted = if (dark) Color(0xFFD0D0D0) else Color(0xFF2E2E2E),
                outline = (if (dark) Color.White else Color.Black).copy(alpha = 0.5f),
            )
        } else colors
    }

    /** Android 12+ wallpaper colours for the System Adaptive theme. */
    @ChecksSdkIntAtLeast(api = Build.VERSION_CODES.S)
    fun dynamicAvailable() = Build.VERSION.SDK_INT >= 31
}
