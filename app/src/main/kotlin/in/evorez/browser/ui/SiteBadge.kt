package `in`.evorez.browser.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import `in`.evorez.browser.design.Evo
import `in`.evorez.browser.model.hostOf

/** An app-like icon with the site's initial; EVO doesn't fetch favicons from third parties. */
@Composable
fun SiteBadge(url: String, title: String, modifier: Modifier = Modifier, size: Dp = 40.dp) {
    val host = hostOf(url)?.removePrefix("www.") ?: title
    val letter = host.firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString() ?: "•"
    val hue = ((host.hashCode() and 0x7fffffff) % 360).toFloat()
    // Yellows and greens look lighter than blues of the same lightness, and the letter is white.
    val lightness = if (hue in 40f..190f) 0.4f else 0.54f
    val letterSize = with(LocalDensity.current) { (size * 0.52f).toSp() }
    Box(
        modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.26f))
            .background(Brush.verticalGradient(listOf(Color.hsl(hue, 0.68f, lightness + 0.08f), Color.hsl((hue + 12f) % 360f, 0.72f, lightness - 0.06f))))
            .clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        Text(letter, style = Evo.type.title.copy(fontSize = letterSize, lineHeight = letterSize * 1.1f, fontWeight = FontWeight.SemiBold), color = Color.White)
    }
}
