package `in`.evorez.browser.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.Dp

/** EVO's icon, drawn like the launcher's. */
@Composable
fun AppMark(size: Dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size).clip(RoundedCornerShape(size * 0.24f))) {
        drawRect(Brush.verticalGradient(listOf(Color(0xFF2B2C33), Color(0xFF0B0C10))))
        // The launcher icon's 108 units, cropped to the middle two thirds as launchers do.
        val unit = this.size.width / 72f
        fun at(x: Float, y: Float) = Offset((x - 18f) * unit, (y - 18f) * unit)
        val light = Color(0xFFF2F3F5)
        val blue = Color(0xFF0A84FF)
        drawLine(light, at(39f, 38f), at(69f, 38f), 7f * unit, StrokeCap.Round)
        drawLine(blue, at(39f, 54f), at(58f, 54f), 7f * unit, StrokeCap.Round)
        drawLine(light, at(39f, 70f), at(69f, 70f), 7f * unit, StrokeCap.Round)
        drawCircle(blue, 4f * unit, at(69f, 54f))
    }
}
