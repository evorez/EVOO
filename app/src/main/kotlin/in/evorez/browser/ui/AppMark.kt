package `in`.evorez.browser.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import `in`.evorez.browser.R

/** EVO's mark: Evorez's winged emblem on black, the same artwork as the launcher icon. */
@Composable
fun AppMark(size: Dp, modifier: Modifier = Modifier) {
    Image(
        painterResource(R.mipmap.ic_launcher_foreground),
        contentDescription = null,
        modifier = modifier.size(size).clip(RoundedCornerShape(size * 0.24f)),
    )
}
