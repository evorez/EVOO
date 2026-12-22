package `in`.evorez.browser.design

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** EVO's own line icons, drawn on a 24-unit grid so the stroke weight can follow the user's icon style. */
@Immutable
class Glyph(private val data: String, val filled: Boolean = false) {
    val path: Path by lazy { PathParser().parsePathString(data).toPath() }
}

object Glyphs {
    val Back = Glyph("M14.5 5.5 L8 12 L14.5 18.5")
    val Forward = Glyph("M9.5 5.5 L16 12 L9.5 18.5")
    val Up = Glyph("M6 15 L12 9 L18 15")
    val Down = Glyph("M6 9 L12 15 L18 9")
    val Reload = Glyph("M19 12 A7 7 0 1 1 16.9 7 M19 3.8 L19 8.5 L14.3 8.5")
    val Close = Glyph("M6.5 6.5 L17.5 17.5 M17.5 6.5 L6.5 17.5")
    val Search = Glyph("M11 4.5 A6.5 6.5 0 1 1 11 17.5 A6.5 6.5 0 1 1 11 4.5 M15.8 15.8 L20 20")
    val Menu = Glyph("M5 8.5 L19 8.5 M5 15.5 L19 15.5")
    val More = Glyph("M5.5 12 L5.51 12 M12 12 L12.01 12 M18.5 12 L18.51 12")
    val Shield = Glyph("M12 3.2 L19 5.8 L19 11 C19 16 16 19.3 12 20.8 C8 19.3 5 16 5 11 L5 5.8 Z")
    val ShieldCheck = Glyph("M12 3.2 L19 5.8 L19 11 C19 16 16 19.3 12 20.8 C8 19.3 5 16 5 11 L5 5.8 Z M8.8 11.8 L11.2 14.2 L15.4 9.8")
    val ShieldOff = Glyph("M12 3.2 L19 5.8 L19 11 C19 16 16 19.3 12 20.8 C8 19.3 5 16 5 11 L5 5.8 Z M4.5 3.5 L19.5 20.5")
    val Lock = Glyph("M7 11 L17 11 L17 19.5 L7 19.5 Z M8.8 11 L8.8 8.2 A3.2 3.2 0 0 1 15.2 8.2 L15.2 11")
    val Warning = Glyph("M12 4 L21 19.5 L3 19.5 Z M12 10 L12 14 M12 16.8 L12 16.81")
    val Plus = Glyph("M12 5 L12 19 M5 12 L19 12")
    val Bookmark = Glyph("M7 4 L17 4 L17 20 L12 16.2 L7 20 Z")
    val BookmarkFilled = Glyph("M7 4 L17 4 L17 20 L12 16.2 L7 20 Z", filled = true)
    val Star = Glyph("M12 4 L14.4 8.9 L19.8 9.7 L15.9 13.5 L16.8 18.9 L12 16.4 L7.2 18.9 L8.1 13.5 L4.2 9.7 L9.6 8.9 Z")
    val StarFilled = Glyph("M12 4 L14.4 8.9 L19.8 9.7 L15.9 13.5 L16.8 18.9 L12 16.4 L7.2 18.9 L8.1 13.5 L4.2 9.7 L9.6 8.9 Z", filled = true)
    val History = Glyph("M4.5 12 A7.5 7.5 0 1 0 6.7 6.7 M4.5 4.8 L4.5 8.8 L8.5 8.8 M12 8 L12 12.3 L15 14")
    val Download = Glyph("M12 4 L12 15 M7.5 11 L12 15.5 L16.5 11 M5 20 L19 20")
    val Settings = Glyph("M4 7 L14 7 M18 7 L20 7 M16 5 A2 2 0 1 1 16 9 A2 2 0 1 1 16 5 M4 17 L6 17 M10 17 L20 17 M8 15 A2 2 0 1 1 8 19 A2 2 0 1 1 8 15")
    val Share = Glyph("M12 14.5 L12 4 M8 8 L12 4 L16 8 M7 11.5 L5.5 11.5 L5.5 20 L18.5 20 L18.5 11.5 L17 11.5")
    val FindInPage = Glyph("M10 4 A6 6 0 1 1 10 16 A6 6 0 1 1 10 4 M14.4 14.4 L20 20 M7.5 10 L12.5 10")
    val Desktop = Glyph("M4 5 L20 5 L20 15.5 L4 15.5 Z M9 20 L15 20 M12 15.5 L12 20")
    val Reader = Glyph("M5 5.5 L19 5.5 M5 10 L19 10 M5 14.5 L15 14.5 M5 19 L17 19")
    val Print = Glyph("M7.5 9 L7.5 4 L16.5 4 L16.5 9 M7.5 17 L4 17 L4 9.5 L20 9.5 L20 17 L16.5 17 M7.5 14 L16.5 14 L16.5 20 L7.5 20 Z")
    val Trash = Glyph("M5 7 L19 7 M9.5 7 L9.5 4.5 L14.5 4.5 L14.5 7 M7 7 L8 20 L16 20 L17 7")
    val Copy = Glyph("M9 9 L19 9 L19 20 L9 20 Z M5 15 L5 4 L15 4")
    val External = Glyph("M14 4.5 L19.5 4.5 L19.5 10 M19.5 4.5 L11 13 M17.5 14 L17.5 19.5 L4.5 19.5 L4.5 6.5 L10 6.5")
    val Home = Glyph("M4 11 L12 4.5 L20 11 M6 9.8 L6 20 L10 20 L10 14.5 L14 14.5 L14 20 L18 20 L18 9.8")
    val Check = Glyph("M5 12.5 L10 17 L19 7.5")
    val Edit = Glyph("M4.5 19.5 L8.5 19.5 L19 9 L15 5 L4.5 15.5 Z M13.2 6.8 L17.2 10.8")
    val Folder = Glyph("M3.5 6.5 L9.5 6.5 L11.5 8.8 L20.5 8.8 L20.5 18.5 L3.5 18.5 Z")
    val Globe = Glyph("M12 3.5 A8.5 8.5 0 1 1 12 20.5 A8.5 8.5 0 1 1 12 3.5 M3.5 12 L20.5 12 M12 3.5 C15.3 6.8 15.3 17.2 12 20.5 M12 3.5 C8.7 6.8 8.7 17.2 12 20.5")
    val Pin = Glyph("M9 4 L15 4 L14.2 10 L18 13 L18 15 L6 15 L6 13 L9.8 10 Z M12 15 L12 20")
    val Private = Glyph("M3.5 11 L20.5 11 M6.5 11 L8 5 L16 5 L17.5 11 M8 13.8 A2.6 2.6 0 1 1 8 19 A2.6 2.6 0 1 1 8 13.8 M16 13.8 A2.6 2.6 0 1 1 16 19 A2.6 2.6 0 1 1 16 13.8 M10.6 16 C11.5 15.4 12.5 15.4 13.4 16")
    val TabSquare = Glyph("M8 4.5 L16 4.5 C18 4.5 19.5 6 19.5 8 L19.5 16 C19.5 18 18 19.5 16 19.5 L8 19.5 C6 19.5 4.5 18 4.5 16 L4.5 8 C4.5 6 6 4.5 8 4.5 Z")
    val Grid = Glyph("M4.5 4.5 L10.5 4.5 L10.5 10.5 L4.5 10.5 Z M13.5 4.5 L19.5 4.5 L19.5 10.5 L13.5 10.5 Z M4.5 13.5 L10.5 13.5 L10.5 19.5 L4.5 19.5 Z M13.5 13.5 L19.5 13.5 L19.5 19.5 L13.5 19.5 Z")
    val Play = Glyph("M8 5.5 L18.5 12 L8 18.5 Z", filled = true)
    val Pause = Glyph("M8.5 5.5 L8.5 18.5 M15.5 5.5 L15.5 18.5")
    val Stop = Glyph("M7 7 L17 7 L17 17 L7 17 Z", filled = true)
    val PictureInPicture = Glyph("M3.5 5 L20.5 5 L20.5 19 L3.5 19 Z M12 12 L18 12 L18 16.5 L12 16.5 Z")
    val QrCode = Glyph("M4 4 L10 4 L10 10 L4 10 Z M14 4 L20 4 L20 10 L14 10 Z M4 14 L10 14 L10 20 L4 20 Z M14 14 L16 14 L16 16 M20 14 L18 14 M14 20 L14 18 M18 18 L20 18 L20 20 L18 20 Z")
    val TextSize = Glyph("M3.5 8 L3.5 5.5 L14 5.5 L14 8 M8.8 5.5 L8.8 19 M13 13.5 L13 12 L20.5 12 L20.5 13.5 M16.8 12 L16.8 19")
    val Server = Glyph("M4 4.5 L20 4.5 L20 10 L4 10 Z M4 14 L20 14 L20 19.5 L4 19.5 Z M7.5 7.2 L7.51 7.2 M7.5 16.8 L7.51 16.8")
    val Filter = Glyph("M4 5 L20 5 L14 12.5 L14 18 L10 20 L10 12.5 Z")
    val Upload = Glyph("M12 15 L12 4 M7.5 8.5 L12 4 L16.5 8.5 M5 20 L19 20")
    val Info = Glyph("M12 3.5 A8.5 8.5 0 1 1 12 20.5 A8.5 8.5 0 1 1 12 3.5 M12 11 L12 16.5 M12 7.8 L12 7.81")
    val Volume = Glyph("M4 9.5 L8 9.5 L12.5 5.5 L12.5 18.5 L8 14.5 L4 14.5 Z M15.5 9 C17 10.5 17 13.5 15.5 15 M18 6.5 C21 9.5 21 14.5 18 17.5")
    val AddToHome = Glyph("M7 3.5 L17 3.5 L17 20.5 L7 20.5 Z M12 8.5 L12 15 M8.8 11.8 L15.2 11.8")
    val Fingerprint = Glyph("M12 11 C12 15 11 17.5 9.5 19.5 M8.5 12 C8.5 10 10 8.5 12 8.5 C14 8.5 15.5 10 15.5 12 C15.5 15 15 17 14 20 M5.5 16 C6 14.5 6 13 6 12 C6 8.7 8.7 6 12 6 C15.3 6 18 8.7 18 12 C18 13.5 18 15 17.5 16.5")
}

@Composable
fun EvoIcon(
    glyph: Glyph,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = Evo.colors.text,
    size: Dp = 22.dp,
) {
    val stroke = LocalIconStroke.current
    val semantics = if (contentDescription != null) {
        Modifier.semantics {
            this.contentDescription = contentDescription
            role = Role.Image
        }
    } else Modifier
    Canvas(modifier.size(size).then(semantics)) {
        val factor = this.size.minDimension / 24f
        scale(factor, factor, pivot = androidx.compose.ui.geometry.Offset.Zero) {
            if (glyph.filled) drawPath(glyph.path, tint)
            drawPath(glyph.path, tint, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}
