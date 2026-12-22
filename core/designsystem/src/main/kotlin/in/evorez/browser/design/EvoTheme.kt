package `in`.evorez.browser.design

import android.os.Build
import android.provider.Settings
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import `in`.evorez.browser.model.AnimationIntensity
import `in`.evorez.browser.model.BlurQuality
import `in`.evorez.browser.model.BrowserSettings
import `in`.evorez.browser.model.IconStyle
import `in`.evorez.browser.model.PerformancePreset
import `in`.evorez.browser.model.ThemeId
import `in`.evorez.browser.model.TypographyStyle

@Immutable
data class EvoMotion(val intensity: AnimationIntensity) {
    val enabled: Boolean get() = intensity != AnimationIntensity.NONE

    /** Springs are interruptible and frame-synchronised; reduced motion snaps. */
    fun <T> spatial(visibilityThreshold: T? = null): FiniteAnimationSpec<T> = when (intensity) {
        AnimationIntensity.FULL -> spring(dampingRatio = 0.82f, stiffness = 420f, visibilityThreshold = visibilityThreshold)
        AnimationIntensity.SUBTLE -> spring(dampingRatio = 1f, stiffness = 900f, visibilityThreshold = visibilityThreshold)
        AnimationIntensity.NONE -> snap()
    }

    fun <T> effects(): FiniteAnimationSpec<T> = when (intensity) {
        AnimationIntensity.FULL -> spring(stiffness = 700f)
        AnimationIntensity.SUBTLE -> spring(stiffness = 1600f)
        AnimationIntensity.NONE -> snap()
    }

    fun size(): FiniteAnimationSpec<IntSize> = spatial(IntSize.VisibilityThreshold)
    fun offset(): FiniteAnimationSpec<IntOffset> = spatial(IntOffset.VisibilityThreshold)
}

@Immutable
data class GlassStyle(
    val opacity: Float,
    val blur: Dp,
    val refraction: Float,
    val blurQuality: BlurQuality,
    val cornerRadius: Dp,
    val adaptiveTint: Boolean,
)

@Immutable
data class EvoType(
    val wordmark: TextStyle,
    val display: TextStyle,
    val title: TextStyle,
    val body: TextStyle,
    val label: TextStyle,
    val caption: TextStyle,
    val overline: TextStyle,
)

private fun typography(style: TypographyStyle): EvoType {
    val display = when (style) {
        TypographyStyle.EDITORIAL -> FontFamily.Serif
        TypographyStyle.SYSTEM -> FontFamily.Default
        TypographyStyle.MONOSPACE -> FontFamily.Monospace
    }
    val body = if (style == TypographyStyle.MONOSPACE) FontFamily.Monospace else FontFamily.SansSerif
    return EvoType(
        wordmark = TextStyle(fontFamily = display, fontWeight = FontWeight.Normal, fontSize = 52.sp, letterSpacing = 0.34.em),
        display = TextStyle(fontFamily = display, fontWeight = FontWeight.Normal, fontSize = 30.sp, lineHeight = 36.sp, letterSpacing = (-0.01).em),
        title = TextStyle(fontFamily = display, fontWeight = FontWeight.Medium, fontSize = 20.sp, lineHeight = 26.sp),
        body = TextStyle(fontFamily = body, fontSize = 16.sp, lineHeight = 22.sp),
        label = TextStyle(fontFamily = body, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 18.sp),
        caption = TextStyle(fontFamily = body, fontSize = 12.5.sp, lineHeight = 16.sp),
        overline = TextStyle(fontFamily = body, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, letterSpacing = 0.16.em),
    )
}

val LocalEvoColors = staticCompositionLocalOf { EvoPalette.colors(ThemeId.LIQUID_GLASS, `in`.evorez.browser.model.AccentColor.SAPPHIRE, false, false) }
val LocalEvoType = staticCompositionLocalOf { typography(TypographyStyle.EDITORIAL) }
val LocalEvoMotion = staticCompositionLocalOf { EvoMotion(AnimationIntensity.FULL) }
val LocalGlass = staticCompositionLocalOf { GlassStyle(0.7f, 22.dp, 0.5f, BlurQuality.BALANCED, 28.dp, true) }
val LocalIconStroke = staticCompositionLocalOf { 1.7f }

object Evo {
    val colors: EvoColors @Composable @ReadOnlyComposable get() = LocalEvoColors.current
    val type: EvoType @Composable @ReadOnlyComposable get() = LocalEvoType.current
    val motion: EvoMotion @Composable @ReadOnlyComposable get() = LocalEvoMotion.current
    val glass: GlassStyle @Composable @ReadOnlyComposable get() = LocalGlass.current
}

@Composable
fun EvoTheme(settings: BrowserSettings, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val systemDark = isSystemInDarkTheme()
    val reducedMotion = remember(context, systemDark) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    var colors = EvoPalette.colors(settings.theme, settings.accent, systemDark, settings.highContrast)
    val dynamic = settings.theme == ThemeId.SYSTEM && Build.VERSION.SDK_INT >= 31
    val scheme = if (dynamic && Build.VERSION.SDK_INT >= 31) {
        val s = if (colors.isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        colors = colors.copy(
            background = s.surface, surface = s.surfaceContainer, surfaceRaised = s.surfaceContainerHigh,
            text = s.onSurface, textMuted = s.onSurfaceVariant, accent = s.primary, onAccent = s.onPrimary,
            glassTint = s.surfaceContainer,
        )
        s
    } else {
        val base = if (colors.isDark) darkColorScheme() else lightColorScheme()
        base.copy(
            primary = colors.accent, onPrimary = colors.onAccent, background = colors.background, onBackground = colors.text,
            surface = colors.surface, onSurface = colors.text, surfaceVariant = colors.surfaceRaised, onSurfaceVariant = colors.textMuted,
            surfaceContainer = colors.surface, surfaceContainerHigh = colors.surfaceRaised, surfaceContainerHighest = colors.surfaceRaised,
            surfaceContainerLow = colors.surface, outline = colors.outline, outlineVariant = colors.outline, error = colors.danger,
            secondaryContainer = colors.surfaceRaised, onSecondaryContainer = colors.text,
        )
    }

    val battery = settings.performance == PerformancePreset.BATTERY_SAVER
    val motion = EvoMotion(
        when {
            reducedMotion -> AnimationIntensity.NONE
            battery && settings.animationIntensity == AnimationIntensity.FULL -> AnimationIntensity.SUBTLE
            else -> settings.animationIntensity
        },
    )
    val glass = GlassStyle(
        opacity = if (settings.highContrast) 0.96f else settings.glassOpacity.coerceIn(0.3f, 1f),
        blur = settings.glassBlurDp.coerceIn(0f, 48f).dp,
        refraction = settings.glassRefraction.coerceIn(0f, 1f),
        blurQuality = if (battery || settings.highContrast) BlurQuality.OFF else settings.blurQuality,
        cornerRadius = settings.cornerRadiusDp.coerceIn(4f, 36f).dp,
        adaptiveTint = settings.adaptiveTint,
    )
    val type = remember(settings.typography) { typography(settings.typography) }
    val stroke = when (settings.iconStyle) {
        IconStyle.FINE -> 1.3f
        IconStyle.REGULAR -> 1.7f
        IconStyle.BOLD -> 2.25f
    }
    CompositionLocalProvider(
        LocalEvoColors provides colors,
        LocalEvoType provides type,
        LocalEvoMotion provides motion,
        LocalGlass provides glass,
        LocalIconStroke provides stroke,
    ) {
        MaterialTheme(
            colorScheme = scheme,
            typography = Typography(
                bodyLarge = type.body, bodyMedium = type.body.copy(fontSize = 14.sp), labelLarge = type.label,
                titleLarge = type.title, headlineSmall = type.title,
            ),
            content = content,
        )
    }
}
