package `in`.evorez.browser.ui

import `in`.evorez.browser.R
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * EVO's mark: the real red-wing artwork every other surface uses
 * (`R.drawable.evo_logo`, the same asset as the launcher icon and the
 * Welcome screen). This used to hand-draw an obsolete black/blue mark on a
 * Canvas, so the badge in the page panel and tab overview did not match
 * the app icon; all surfaces now render the shipped artwork.
 *
 * The asset carries transparent padding around the wing, so it is drawn
 * slightly over-sized for the wing itself to fill [size] — the same
 * treatment favicons get in `FaviconIcon`.
 */
@Composable
fun AppMark(size: Dp, modifier: Modifier = Modifier) {
    Image(
        painter = painterResource(R.drawable.evo_logo),
        contentDescription = null,
        contentScale = ContentScale.Fit,
        modifier = modifier.size(size * 1.18f).clip(RoundedCornerShape(size * 0.24f)),
    )
}
