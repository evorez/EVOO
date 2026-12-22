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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import `in`.evorez.browser.design.Evo
import `in`.evorez.browser.model.hostOf

/** A lettered tile standing in for a site icon; EVO doesn't fetch favicons from third parties. */
@Composable
fun SiteBadge(url: String, title: String, size: Dp = 40.dp, modifier: Modifier = Modifier) {
    val host = hostOf(url)?.removePrefix("www.") ?: title
    val letter = host.firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString() ?: "•"
    val hue = ((host.hashCode() and 0x7fffffff) % 360).toFloat()
    val dark = Evo.colors.isDark
    Box(
        modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.34f))
            .background(Color.hsl(hue, 0.32f, if (dark) 0.24f else 0.88f))
            .clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        Text(letter, style = Evo.type.title, color = Color.hsl(hue, 0.45f, if (dark) 0.84f else 0.3f))
    }
}
