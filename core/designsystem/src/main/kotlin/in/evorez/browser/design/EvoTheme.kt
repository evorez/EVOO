package `in`.evorez.browser.design

import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import `in`.evorez.browser.model.AccentColor
import `in`.evorez.browser.model.AnimationIntensity
import `in`.evorez.browser.model.BrowserSettings
import `in`.evorez.browser.model.GlassSettings
import `in`.evorez.browser.model.IconStyle
import `in`.evorez.browser.model.PerformancePreset
import `in`.evorez.browser.model.ThemeId
import `in`.evorez.browser.model.TypographyStyle

/** [stiffness] and [damping] shape the springs; [sensitivity] scales gesture distances. */
@Immutable
data class EvoMotion(
    val intensity: AnimationIntensity,
    val stiffness: Float = 420f,
    val damping: Float = 0.82f,
    val sensitivity: Float = 1f,
) {
    val enabled: Boolean get() = intensity != AnimationIntensity.NONE

    /** Springs are interruptible and frame-synchronised; reduced motion snaps. */
    fun <T> spatial(visibilityThreshold: T? = null): FiniteAnimationSpec<T> = when (intensity) {
        AnimationIntensity.FULL -> spring(dampingRatio = damping, stiffness = stiffness, visibilityThreshold = visibilityThreshold)
        AnimationIntensity.SUBTLE -> spring(dampingRatio = 1f, stiffness = stiffness * 2f, visibilityThreshold = visibilityThreshold)
        AnimationIntensity.NONE -> snap()
    }

    fun <T> effects(): FiniteAnimationSpec<T> = when (intensity) {
        AnimationIntensity.FULL -> spring(stiffness = stiffness * 1.7f)
        AnimationIntensity.SUBTLE -> spring(stiffness = stiffness * 3.8f)
        AnimationIntensity.NONE -> snap()
    }

    fun size(): FiniteAnimationSpec<IntSize> = spatial(IntSize.VisibilityThreshold)
    fun offset(): FiniteAnimationSpec<IntOffset> = spatial(IntOffset.VisibilityThreshold)
}

@Immutable
data class EvoType(
    val wordmark: TextStyle,
    val display: TextStyle,
    val title: TextStyle,
    /** Bar titles, row emphasis and default buttons: body size, but heavier. */
    val headline: TextStyle,
    val body: TextStyle,
    val label: TextStyle,
    val caption: TextStyle,
    val overline: TextStyle,
)

/** Inter, instanced from the variable font at the weights EVO uses and one optical size. */
@OptIn(ExperimentalTextApi::class)
private fun inter(opticalSize: Float) = FontFamily(
    listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold).map { weight ->
        Font(
            R.font.inter_variable,
            weight = weight,
            variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight), FontVariation.Setting("opsz", opticalSize)),
        )
    },
)

private val InterText by lazy { inter(14f) }
private val InterDisplay by lazy { inter(32f) }

private fun typography(style: TypographyStyle): EvoType {
    val display = when (style) {
        TypographyStyle.MODERN -> InterDisplay
        TypographyStyle.EDITORIAL -> FontFamily.Serif
        TypographyStyle.SYSTEM -> FontFamily.Default
        TypographyStyle.MONOSPACE -> FontFamily.Monospace
    }
    val body = when (style) {
        TypographyStyle.MODERN, TypographyStyle.EDITORIAL -> InterText
        TypographyStyle.SYSTEM -> FontFamily.SansSerif
        TypographyStyle.MONOSPACE -> FontFamily.Monospace
    }
    val modern = style == TypographyStyle.MODERN
    val heading = if (modern || style == TypographyStyle.SYSTEM) FontWeight.Bold else FontWeight.Normal
    return EvoType(
        wordmark = TextStyle(fontFamily = display, fontWeight = heading, fontSize = 56.sp, letterSpacing = if (style == TypographyStyle.EDITORIAL) 0.1.em else (-0.03).em),
        display = TextStyle(fontFamily = display, fontWeight = heading, fontSize = 32.sp, lineHeight = 39.sp, letterSpacing = (-0.022).em),
        title = TextStyle(fontFamily = display, fontWeight = if (modern) FontWeight.SemiBold else FontWeight.Medium, fontSize = 20.sp, lineHeight = 26.sp, letterSpacing = (-0.01).em),
        headline = TextStyle(fontFamily = body, fontWeight = FontWeight.SemiBold, fontSize = 16.5.sp, lineHeight = 22.sp, letterSpacing = (-0.012).em),
        body = TextStyle(fontFamily = body, fontSize = 16.5.sp, lineHeight = 22.sp, letterSpacing = (-0.012).em),
        label = TextStyle(fontFamily = body, fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeight = 20.sp, letterSpacing = (-0.01).em),
        caption = TextStyle(fontFamily = body, fontSize = 13.sp, lineHeight = 18.sp),
        overline = TextStyle(fontFamily = body, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp, letterSpacing = (-0.01).em),
    )
}

val LocalEvoColors = staticCompositionLocalOf { EvoPalette.colors(ThemeId.LIQUID_GLASS, AccentColor.SAPPHIRE, false, false) }
val LocalEvoType = staticCompositionLocalOf { typography(TypographyStyle.SYSTEM) }
val LocalEvoMotion = staticCompositionLocalOf { EvoMotion(AnimationIntensity.FULL) }
val LocalGlass = staticCompositionLocalOf { glassStyle(GlassSettings(), canBlur = true) }
val LocalIconStroke = staticCompositionLocalOf { 1.75f }

/** How much larger or smaller than usual the interface is drawn. */
val LocalUiScale = staticCompositionLocalOf { 1f }

/** Applies the interface density setting; each dialog window needs it again. */
@Composable
internal fun ScaledDensity(content: @Composable () -> Unit) {
    val scale = LocalUiScale.current
    val device = LocalResources.current.displayMetrics.density
    val current = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(device * scale, current.fontScale), content = content)
}

object Evo {
    val colors: EvoColors @Composable @ReadOnlyComposable get() = LocalEvoColors.current
    val type: EvoType @Composable @ReadOnlyComposable get() = LocalEvoType.current
    val motion: EvoMotion @Composable @ReadOnlyComposable get() = LocalEvoMotion.current
    val glass: GlassStyle @Composable @ReadOnlyComposable get() = LocalGlass.current
}

/**
 * Colours for glass that lies over a page: light over light pages and dark over dark ones,
 * whatever the theme, blending from one to the other as the page changes.
 */
@Composable
fun GlassOver(dark: Boolean, content: @Composable () -> Unit) {
    val colors = Evo.colors
    val towardsDark by animateFloatAsState(if (dark) 1f else 0f, Evo.motion.effects(), label = "glass side")
    val shown = remember(colors, towardsDark) {
        when (towardsDark) {
            0f -> EvoPalette.side(colors, dark = false)
            1f -> EvoPalette.side(colors, dark = true)
            else -> EvoPalette.between(EvoPalette.side(colors, dark = false), EvoPalette.side(colors, dark = true), towardsDark)
        }
    }
    CompositionLocalProvider(LocalEvoColors provides shown, content = content)
}

/** Whether Android's "Remove animations" (animator scale 0) is on, followed live. */
@Composable
private fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    fun read() = Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    var reduced by remember(context) { mutableStateOf(read()) }
    DisposableEffect(context) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                reduced = read()
            }
        }
        context.contentResolver.registerContentObserver(Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, observer)
        reduced = read()
        onDispose { context.contentResolver.unregisterContentObserver(observer) }
    }
    return reduced
}

@Composable
fun EvoTheme(settings: BrowserSettings, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val systemDark = isSystemInDarkTheme()
    val reducedMotion = rememberReducedMotion()
    var colors = EvoPalette.colors(settings.theme, settings.accent, systemDark, settings.highContrast)
    val custom = settings.customAccent?.let { Color(it) }
    if (custom != null) colors = with(EvoPalette) { colors.withAccent(custom) }
    val dynamic = settings.theme == ThemeId.SYSTEM && Build.VERSION.SDK_INT >= 31
    val scheme = if (dynamic) {
        val s = if (colors.isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        colors = colors.copy(
            background = s.surface, surface = s.surfaceContainer, surfaceRaised = s.surfaceContainerHigh,
            text = s.onSurface, textMuted = s.onSurfaceVariant, accent = s.primary, onAccent = s.onPrimary,
            glassTint = if (colors.isDark) s.surfaceContainerHigh else s.surfaceContainer, separator = s.outlineVariant.copy(alpha = 0.6f),
        )
        if (custom != null) colors = with(EvoPalette) { colors.withAccent(custom) }
        s.copy(primary = colors.accent, onPrimary = colors.onAccent)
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
    val look = settings.motion
    val motion = EvoMotion(
        intensity = when {
            reducedMotion -> AnimationIntensity.NONE
            battery && settings.animationIntensity == AnimationIntensity.FULL -> AnimationIntensity.SUBTLE
            else -> settings.animationIntensity
        },
        stiffness = look.stiffness.toFloat(),
        damping = look.damping / 100f,
        sensitivity = look.gestureSensitivity / 100f,
    )
    val glass = glassStyle(
        settings.glass,
        canBlur = Build.VERSION.SDK_INT >= 31,
        highContrast = settings.highContrast,
        batterySaver = battery,
    )
    val type = remember(settings.typography) { typography(settings.typography) }
    val stroke = when (settings.iconStyle) {
        IconStyle.FINE -> 1.35f
        IconStyle.REGULAR -> 1.75f
        IconStyle.BOLD -> 2.3f
    }
    CompositionLocalProvider(
        LocalEvoColors provides colors,
        LocalEvoType provides type,
        LocalEvoMotion provides motion,
        LocalGlass provides glass,
        LocalIconStroke provides stroke,
        LocalUiScale provides settings.density.scale,
    ) {
        ScaledDensity {
            MaterialTheme(
                colorScheme = scheme,
                typography = Typography(
                    bodyLarge = type.body, bodyMedium = type.body.copy(fontSize = 14.sp), labelLarge = type.label,
                    titleLarge = type.title, headlineSmall = type.title,
                ),
            ) {
                // The Material theme installs its ripple, so this has to sit inside it.
                CompositionLocalProvider(LocalIndication provides PressHighlight, content = content)
            }
        }
    }
}
