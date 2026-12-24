package `in`.evorez.browser.ui.browser

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import `in`.evorez.browser.design.EvoColors
import `in`.evorez.browser.model.HomeBackdrop

/** A soft light: a colour, where its middle is, and how far it reaches, as parts of the page. */
private class Glow(val color: Long, val x: Float, val y: Float, val reach: Float)

private fun glows(backdrop: HomeBackdrop): List<Glow> = when (backdrop) {
    HomeBackdrop.AURORA -> listOf(
        Glow(0xFF5AC8FA, 0.05f, 0.02f, 0.75f), Glow(0xFF5E5CE6, 0.98f, 0.12f, 0.8f),
        Glow(0xFFFF6FB5, 0.9f, 0.72f, 0.75f), Glow(0xFF64D2FF, 0.02f, 0.9f, 0.8f),
    )
    HomeBackdrop.DAWN -> listOf(
        Glow(0xFFFFB36B, 0.1f, 0.0f, 0.8f), Glow(0xFFFF6482, 0.95f, 0.2f, 0.8f),
        Glow(0xFFFFD60A, 0.1f, 0.75f, 0.6f), Glow(0xFFBF5AF2, 0.95f, 0.95f, 0.75f),
    )
    HomeBackdrop.LAGOON -> listOf(
        Glow(0xFF40C8E0, 0.0f, 0.05f, 0.85f), Glow(0xFF0A84FF, 1.0f, 0.3f, 0.8f),
        Glow(0xFF66D4CF, 0.1f, 0.85f, 0.8f), Glow(0xFF5E5CE6, 0.95f, 1.0f, 0.65f),
    )
    HomeBackdrop.MEADOW -> listOf(
        Glow(0xFF30D158, 0.0f, 0.0f, 0.75f), Glow(0xFF66D4CF, 1.0f, 0.15f, 0.8f),
        Glow(0xFFFFD60A, 0.95f, 0.8f, 0.65f), Glow(0xFF30B0C7, 0.05f, 0.95f, 0.8f),
    )
    HomeBackdrop.DUSK -> listOf(
        Glow(0xFF5E5CE6, 0.05f, 0.0f, 0.9f), Glow(0xFFBF5AF2, 1.0f, 0.25f, 0.8f),
        Glow(0xFFFF375F, 0.85f, 0.95f, 0.7f), Glow(0xFF0A84FF, 0.0f, 0.8f, 0.75f),
    )
    HomeBackdrop.PLAIN -> emptyList()
}

/** Paints the start page: soft lights on the theme's background, quiet enough to read text on. */
internal fun Modifier.homeBackdrop(backdrop: HomeBackdrop, colors: EvoColors): Modifier = drawWithCache {
    val base = if (backdrop == HomeBackdrop.PLAIN || !colors.isDark) colors.background else lerp(colors.background, Color(0xFF14141F), 0.7f)
    val strength = if (colors.isDark) 0.42f else 0.38f
    val brushes = glows(backdrop).map { glow ->
        val color = Color(glow.color)
        Brush.radialGradient(
            0f to color.copy(alpha = strength),
            0.45f to color.copy(alpha = strength * 0.5f),
            1f to color.copy(alpha = 0f),
            center = Offset(size.width * glow.x, size.height * glow.y),
            radius = (maxOf(size.width, size.height * 0.62f) * glow.reach).coerceAtLeast(1f),
        )
    }
    onDrawBehind {
        drawRect(base)
        brushes.forEach { drawRect(it) }
    }
}
