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
    /** The hairline between the rows of a card. */
    val separator: Color,
    /** The grey of quiet controls: search fields, chips and secondary buttons. */
    val fill: Color,
    val glassTint: Color,
    val glassHighlight: Color,
    val danger: Color,
    val success: Color,
    val warning: Color,
    val privateAccent: Color,
)

object EvoPalette {
    fun accent(accent: AccentColor, dark: Boolean): Color = when (accent) {
        AccentColor.SAPPHIRE -> if (dark) Color(0xFF0A84FF) else Color(0xFF007AFF)
        AccentColor.AMETHYST -> if (dark) Color(0xFFBF5AF2) else Color(0xFFAF52DE)
        AccentColor.CRIMSON -> if (dark) Color(0xFFFF375F) else Color(0xFFFF2D55)
        AccentColor.EMERALD -> if (dark) Color(0xFF30D158) else Color(0xFF248A3D)
        AccentColor.GOLDEN -> if (dark) Color(0xFFFFD60A) else Color(0xFFA05A00)
    }

    /** White wherever it can be read, the way labels sit on tinted buttons; ink on the bright accents. */
    private fun onAccent(accent: Color) = if (contrast(accent, Color.White) >= MIN_CONTRAST) Color.White else INK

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
        )
    }

    /** [colors] themselves when they are [dark], or not, as asked; else neutral ones that are, with the same accent. */
    internal fun side(colors: EvoColors, dark: Boolean): EvoColors {
        if (colors.isDark == dark) return colors
        val other = colors(ThemeId.LIQUID_GLASS, AccentColor.SAPPHIRE, systemDark = dark, highContrast = false)
        val accent = readable(colors.accent, other.glassTint)
        return other.copy(accent = accent, onAccent = onAccent(accent))
    }

    internal fun between(light: EvoColors, dark: EvoColors, fraction: Float): EvoColors = (if (fraction < 0.5f) light else dark).copy(
        text = lerp(light.text, dark.text, fraction),
        textMuted = lerp(light.textMuted, dark.textMuted, fraction),
        accent = lerp(light.accent, dark.accent, fraction),
        fill = lerp(light.fill, dark.fill, fraction),
        glassTint = lerp(light.glassTint, dark.glassTint, fraction),
        privateAccent = lerp(light.privateAccent, dark.privateAccent, fraction),
    )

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
        onAccent = onAccent(accent),
        outline = Color(text).copy(alpha = if (dark) 0.14f else 0.10f),
        separator = if (dark) Color(0xFF545458).copy(alpha = 0.55f) else Color(0xFF3C3C43).copy(alpha = 0.16f),
        fill = Color(0xFF787880).copy(alpha = if (dark) 0.26f else 0.13f),
        // Dark glass is a shade lighter than the cards, or it would sink into a dark page.
        glassTint = if (dark) lerp(Color(surface), Color.White, 0.06f) else Color(surface),
        glassHighlight = Color.White.copy(alpha = if (dark) 0.22f else 0.75f),
        danger = if (dark) Color(0xFFFF453A) else Color(0xFFE0281E),
        success = if (dark) Color(0xFF30D158) else Color(0xFF248A3D),
        warning = if (dark) Color(0xFFFF9F0A) else Color(0xFFB25000),
        privateAccent = if (dark) Color(0xFF7D7AFF) else Color(0xFF5856D6),
    )

    fun colors(theme: ThemeId, accentColor: AccentColor, systemDark: Boolean, highContrast: Boolean): EvoColors {
        val dark = when (theme) {
            ThemeId.OBSIDIAN, ThemeId.MIDNIGHT -> true
            ThemeId.PORCELAIN -> false
            ThemeId.LIQUID_GLASS, ThemeId.SYSTEM -> systemDark
        }
        val accent = accent(accentColor, dark)
        val colors = when (theme) {
            ThemeId.OBSIDIAN -> base(true, 0xFF000000, 0xFF111113, 0xFF1B1B1E, 0xFFF2F2F7, 0xFF8E8E93, accent)
            ThemeId.MIDNIGHT -> base(true, 0xFF0A0F1F, 0xFF121A30, 0xFF1B2540, 0xFFE4E9F7, 0xFF8E9AB9, accent)
            ThemeId.PORCELAIN -> base(false, 0xFFF6F3EE, 0xFFFFFCF7, 0xFFFFFFFF, 0xFF1D1B17, 0xFF6F6A61, accent)
            ThemeId.LIQUID_GLASS, ThemeId.SYSTEM ->
                if (dark) base(true, 0xFF000000, 0xFF1C1C1E, 0xFF2C2C2E, 0xFFFFFFFF, 0xFF98989F, accent)
                else base(false, 0xFFF2F2F7, 0xFFFFFFFF, 0xFFFFFFFF, 0xFF000000, 0xFF6C6C72, accent)
        }
        return if (highContrast) {
            colors.copy(
                text = if (dark) Color.White else Color.Black,
                textMuted = if (dark) Color(0xFFD0D0D0) else Color(0xFF2E2E2E),
                outline = (if (dark) Color.White else Color.Black).copy(alpha = 0.5f),
                separator = (if (dark) Color.White else Color.Black).copy(alpha = 0.4f),
            )
        } else colors
    }

    /** The green of a switch that is on. */
    val SWITCH_ON = Color(0xFF34C759)

    /** The backgrounds of icon tiles in lists. */
    object Tiles {
        val Blue = Color(0xFF007AFF)
        val Sky = Color(0xFF32ADE6)
        val Teal = Color(0xFF30B0C7)
        val Green = Color(0xFF34C759)
        val Orange = Color(0xFFFF9500)
        val Red = Color(0xFFFF3B30)
        val Pink = Color(0xFFFF2D55)
        val Purple = Color(0xFFAF52DE)
        val Indigo = Color(0xFF5856D6)
        val Brown = Color(0xFFA2845E)
        val Grey = Color(0xFF8E8E93)
        val Black = Color(0xFF2C2C2E)
    }

    /** Android 12+ wallpaper colours for the System Adaptive theme. */
    @ChecksSdkIntAtLeast(api = Build.VERSION_CODES.S)
    fun dynamicAvailable() = Build.VERSION.SDK_INT >= 31
}
