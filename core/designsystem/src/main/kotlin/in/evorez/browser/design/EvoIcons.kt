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

/**
 * Line icons on a 24-unit grid, so the stroke weight can follow the user's icon style.
 * Path data is from Lucide (ISC License; parts derive from Feather, MIT), see
 * assets/licenses/Lucide.txt.
 */
@Immutable
class Glyph(private val data: String, val filled: Boolean = false) {
    val path: Path by lazy { PathParser().parsePathString(data).toPath() }
}

object Glyphs {
    val Back = Glyph("M15 18l-6 -6l6 -6")
    val Forward = Glyph("M9 18l6 -6l-6 -6")
    val Up = Glyph("M18 15l-6 -6l-6 6")
    val Down = Glyph("M6 9l6 6l6 -6")
    val UpDown = Glyph("M7 15l5 5l5 -5 M7 9l5 -5l5 5")
    val Reload = Glyph("M21 12a9 9 0 1 1 -9 -9c2.52 0 4.93 1 6.74 2.74L21 8 M21 3v5h-5")
    val Close = Glyph("M18 6L6 18 M6 6l12 12")
    val Search = Glyph("M21 21l-4.34 -4.34 M3 11a8 8 0 1 0 16 0a8 8 0 1 0 -16 0Z")
    val Menu = Glyph("M11 12a1 1 0 1 0 2 0a1 1 0 1 0 -2 0Z M18 12a1 1 0 1 0 2 0a1 1 0 1 0 -2 0Z M4 12a1 1 0 1 0 2 0a1 1 0 1 0 -2 0Z")
    val More = Glyph("M11 12a1 1 0 1 0 2 0a1 1 0 1 0 -2 0Z M18 12a1 1 0 1 0 2 0a1 1 0 1 0 -2 0Z M4 12a1 1 0 1 0 2 0a1 1 0 1 0 -2 0Z")
    val MoreVertical = Glyph("M11 12a1 1 0 1 0 2 0a1 1 0 1 0 -2 0Z M11 5a1 1 0 1 0 2 0a1 1 0 1 0 -2 0Z M11 19a1 1 0 1 0 2 0a1 1 0 1 0 -2 0Z")
    val Shield = Glyph("M20 13c0 5 -3.5 7.5 -7.66 8.95a1 1 0 0 1 -.67 -.01C7.5 20.5 4 18 4 13V6a1 1 0 0 1 1 -1c2 0 4.5 -1.2 6.24 -2.72a1.17 1.17 0 0 1 1.52 0C14.51 3.81 17 5 19 5a1 1 0 0 1 1 1Z")
    val ShieldCheck = Glyph("M20 13c0 5 -3.5 7.5 -7.66 8.95a1 1 0 0 1 -.67 -.01C7.5 20.5 4 18 4 13V6a1 1 0 0 1 1 -1c2 0 4.5 -1.2 6.24 -2.72a1.17 1.17 0 0 1 1.52 0C14.51 3.81 17 5 19 5a1 1 0 0 1 1 1Z M9 12l2 2l4 -4")
    val ShieldOff = Glyph("M2 2l20 20 M5 5a1 1 0 0 0 -1 1v7c0 5 3.5 7.5 7.67 8.94a1 1 0 0 0 .67 .01c2.35 -.82 4.48 -1.97 5.9 -3.71 M9.309 3.652A12.3 12.3 0 0 0 11.24 2.28a1.17 1.17 0 0 1 1.52 0C14.51 3.81 17 5 19 5a1 1 0 0 1 1 1v7a10 10 0 0 1 -.08 1.264")
    val Lock = Glyph("M5 11H19A2 2 0 0 1 21 13V20A2 2 0 0 1 19 22H5A2 2 0 0 1 3 20V13A2 2 0 0 1 5 11Z M7 11V7a5 5 0 0 1 10 0v4")
    val LockOpen = Glyph("M5 11H19A2 2 0 0 1 21 13V20A2 2 0 0 1 19 22H5A2 2 0 0 1 3 20V13A2 2 0 0 1 5 11Z M7 11V7a5 5 0 0 1 9.9 -1")
    val Warning = Glyph("M21.73 18l-8 -14a2 2 0 0 0 -3.48 0l-8 14A2 2 0 0 0 4 21h16a2 2 0 0 0 1.73 -3 M12 9v4 M12 17h.01")
    val Plus = Glyph("M5 12h14 M12 5v14")
    val Bookmark = Glyph("M17 3a2 2 0 0 1 2 2v15a1 1 0 0 1 -1.496 .868l-4.512 -2.578a2 2 0 0 0 -1.984 0l-4.512 2.578A1 1 0 0 1 5 20V5a2 2 0 0 1 2 -2Z")
    val BookmarkFilled = Glyph("M17 3a2 2 0 0 1 2 2v15a1 1 0 0 1 -1.496 .868l-4.512 -2.578a2 2 0 0 0 -1.984 0l-4.512 2.578A1 1 0 0 1 5 20V5a2 2 0 0 1 2 -2Z", filled = true)
    val Star = Glyph("M11.525 2.295a.53 .53 0 0 1 .95 0l2.31 4.679a2.12 2.12 0 0 0 1.595 1.16l5.166 .756a.53 .53 0 0 1 .294 .904l-3.736 3.638a2.12 2.12 0 0 0 -.611 1.878l.882 5.14a.53 .53 0 0 1 -.771 .56l-4.618 -2.428a2.12 2.12 0 0 0 -1.973 0L6.396 21.01a.53 .53 0 0 1 -.77 -.56l.881 -5.139a2.12 2.12 0 0 0 -.611 -1.879L2.16 9.795a.53 .53 0 0 1 .294 -.906l5.165 -.755a2.12 2.12 0 0 0 1.597 -1.16Z")
    val StarFilled = Glyph("M11.525 2.295a.53 .53 0 0 1 .95 0l2.31 4.679a2.12 2.12 0 0 0 1.595 1.16l5.166 .756a.53 .53 0 0 1 .294 .904l-3.736 3.638a2.12 2.12 0 0 0 -.611 1.878l.882 5.14a.53 .53 0 0 1 -.771 .56l-4.618 -2.428a2.12 2.12 0 0 0 -1.973 0L6.396 21.01a.53 .53 0 0 1 -.77 -.56l.881 -5.139a2.12 2.12 0 0 0 -.611 -1.879L2.16 9.795a.53 .53 0 0 1 .294 -.906l5.165 -.755a2.12 2.12 0 0 0 1.597 -1.16Z", filled = true)
    val History = Glyph("M3 12a9 9 0 1 0 9 -9a9.75 9.75 0 0 0 -6.74 2.74L3 8 M3 3v5h5 M12 7v5l4 2")
    val Download = Glyph("M12 17V3 M6 11l6 6l6 -6 M19 21H5")
    val Settings = Glyph("M9.671 4.136a2.34 2.34 0 0 1 4.659 0a2.34 2.34 0 0 0 3.319 1.915a2.34 2.34 0 0 1 2.33 4.033a2.34 2.34 0 0 0 0 3.831a2.34 2.34 0 0 1 -2.33 4.033a2.34 2.34 0 0 0 -3.319 1.915a2.34 2.34 0 0 1 -4.659 0a2.34 2.34 0 0 0 -3.32 -1.915a2.34 2.34 0 0 1 -2.33 -4.033a2.34 2.34 0 0 0 0 -3.831A2.34 2.34 0 0 1 6.35 6.051a2.34 2.34 0 0 0 3.319 -1.915 M9 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0Z")
    val Sliders = Glyph("M10 5H3 M12 19H3 M14 3v4 M16 17v4 M21 12h-9 M21 19h-5 M21 5h-7 M8 10v4 M8 12H3")
    val Share = Glyph("M12 2v13 M16 6l-4 -4l-4 4 M4 12v8a2 2 0 0 0 2 2h12a2 2 0 0 0 2 -2v-8")
    val Send = Glyph("M22 2L11 13 M22 2l-7 20-4-9-9-4 20-7z")
    val Lightbulb = Glyph("M15 14c.2-1 .7-1.7 1.5-2.5 1-.9 1.5-2.2 1.5-3.5A6 6 0 0 0 6 8c0 1 .2 2.2 1.5 3.5.7.7 1.3 1.5 1.5 2.5 M9 18h6 M10 22h4")
    val FindInPage = Glyph("M21 5H3 M10 12H3 M10 19H3 M14 15a3 3 0 1 0 6 0a3 3 0 1 0 -6 0Z M21 19l-1.9 -1.9")
    val Desktop = Glyph("M4 3H20A2 2 0 0 1 22 5V15A2 2 0 0 1 20 17H4A2 2 0 0 1 2 15V5A2 2 0 0 1 4 3Z M8 21L16 21 M12 17L12 21")
    val Reader = Glyph("M12 5v16 M20.001 19A2 2 0 0 0 22 17V5a2 2 0 0 0 -1.999 -2L16 3.002A5 5 0 0 0 12 5a5 5 0 0 0 -4 -2H4a2 2 0 0 0 -2 2v12a2 2 0 0 0 1.999 2H8a5 5 0 0 1 4 2a5 5 0 0 1 4 -2Z")
    val Print = Glyph("M6 18H4a2 2 0 0 1 -2 -2v-5a2 2 0 0 1 2 -2h16a2 2 0 0 1 2 2v5a2 2 0 0 1 -2 2h-2 M6 9V3a1 1 0 0 1 1 -1h10a1 1 0 0 1 1 1v6 M7 14H17A1 1 0 0 1 18 15V21A1 1 0 0 1 17 22H7A1 1 0 0 1 6 21V15A1 1 0 0 1 7 14Z")
    val Trash = Glyph("M10 11v6 M14 11v6 M19 6v14a2 2 0 0 1 -2 2H7a2 2 0 0 1 -2 -2V6 M3 6h18 M8 6V4a2 2 0 0 1 2 -2h4a2 2 0 0 1 2 2v2")
    val Copy = Glyph("M10 8H20A2 2 0 0 1 22 10V20A2 2 0 0 1 20 22H10A2 2 0 0 1 8 20V10A2 2 0 0 1 10 8Z M4 16c-1.1 0 -2 -.9 -2 -2V4c0 -1.1 .9 -2 2 -2h10c1.1 0 2 .9 2 2")
    val External = Glyph("M15 3h6v6 M10 14L21 3 M18 13v6a2 2 0 0 1 -2 2H5a2 2 0 0 1 -2 -2V8a2 2 0 0 1 2 -2h6")
    val Home = Glyph("M15 21v-8a1 1 0 0 0 -1 -1h-4a1 1 0 0 0 -1 1v8 M3 10a2 2 0 0 1 .709 -1.528l7 -6a2 2 0 0 1 2.582 0l7 6A2 2 0 0 1 21 10v9a2 2 0 0 1 -2 2H5a2 2 0 0 1 -2 -2Z")
    val Check = Glyph("M20 6L9 17l-5 -5")
    val Edit = Glyph("M21.174 6.812a1 1 0 0 0 -3.986 -3.987L3.842 16.174a2 2 0 0 0 -.5 .83l-1.321 4.352a.5 .5 0 0 0 .623 .622l4.353 -1.32a2 2 0 0 0 .83 -.497Z M15 5l4 4")
    val Folder = Glyph("M20 20a2 2 0 0 0 2 -2V8a2 2 0 0 0 -2 -2h-7.9a2 2 0 0 1 -1.69 -.9L9.6 3.9A2 2 0 0 0 7.93 3H4a2 2 0 0 0 -2 2v13a2 2 0 0 0 2 2Z")
    val Globe = Glyph("M2 12a10 10 0 1 0 20 0a10 10 0 1 0 -20 0Z M12 2a14.5 14.5 0 0 0 0 20a14.5 14.5 0 0 0 0 -20 M2 12h20")
    val Pin = Glyph("M12 17v5 M9 10.76a2 2 0 0 1 -1.11 1.79l-1.78 .9A2 2 0 0 0 5 15.24V16a1 1 0 0 0 1 1h12a1 1 0 0 0 1 -1v-.76a2 2 0 0 0 -1.11 -1.79l-1.78 -.9A2 2 0 0 1 15 10.76V7a1 1 0 0 1 1 -1a2 2 0 0 0 0 -4H8a2 2 0 0 0 0 4a1 1 0 0 1 1 1Z")
    val Private = Glyph("M14 18a2 2 0 0 0 -4 0 M19 11l-2.11 -6.657a2 2 0 0 0 -2.752 -1.148l-1.276 .61A2 2 0 0 1 12 4H8.5a2 2 0 0 0 -1.925 1.456L5 11 M2 11h20 M14 18a3 3 0 1 0 6 0a3 3 0 1 0 -6 0Z M4 18a3 3 0 1 0 6 0a3 3 0 1 0 -6 0Z")
    val TabSquare = Glyph("M5 3H19A2 2 0 0 1 21 5V19A2 2 0 0 1 19 21H5A2 2 0 0 1 3 19V5A2 2 0 0 1 5 3Z")
    val Tabs = Glyph("M10 8H20A2 2 0 0 1 22 10V20A2 2 0 0 1 20 22H10A2 2 0 0 1 8 20V10A2 2 0 0 1 10 8Z M4 16c-1.1 0 -2 -.9 -2 -2V4c0 -1.1 .9 -2 2 -2h10c1.1 0 2 .9 2 2")
    val Grid = Glyph("M4 3H9A1 1 0 0 1 10 4V9A1 1 0 0 1 9 10H4A1 1 0 0 1 3 9V4A1 1 0 0 1 4 3Z M15 3H20A1 1 0 0 1 21 4V9A1 1 0 0 1 20 10H15A1 1 0 0 1 14 9V4A1 1 0 0 1 15 3Z M15 14H20A1 1 0 0 1 21 15V20A1 1 0 0 1 20 21H15A1 1 0 0 1 14 20V15A1 1 0 0 1 15 14Z M4 14H9A1 1 0 0 1 10 15V20A1 1 0 0 1 9 21H4A1 1 0 0 1 3 20V15A1 1 0 0 1 4 14Z")
    val List = Glyph("M4 3H9A1 1 0 0 1 10 4V9A1 1 0 0 1 9 10H4A1 1 0 0 1 3 9V4A1 1 0 0 1 4 3Z M4 14H9A1 1 0 0 1 10 15V20A1 1 0 0 1 9 21H4A1 1 0 0 1 3 20V15A1 1 0 0 1 4 14Z M14 4h7 M14 9h7 M14 15h7 M14 20h7")
    val Carousel = Glyph("M2 3v18 M8 3H16A2 2 0 0 1 18 5V19A2 2 0 0 1 16 21H8A2 2 0 0 1 6 19V5A2 2 0 0 1 8 3Z M22 3v18")
    val Play = Glyph("M5 5a2 2 0 0 1 3.008 -1.728l11.997 6.998a2 2 0 0 1 .003 3.458l-12 7A2 2 0 0 1 5 19Z", filled = true)
    val Pause = Glyph("M15 3H18A1 1 0 0 1 19 4V20A1 1 0 0 1 18 21H15A1 1 0 0 1 14 20V4A1 1 0 0 1 15 3Z M6 3H9A1 1 0 0 1 10 4V20A1 1 0 0 1 9 21H6A1 1 0 0 1 5 20V4A1 1 0 0 1 6 3Z")
    val Stop = Glyph("M5 3H19A2 2 0 0 1 21 5V19A2 2 0 0 1 19 21H5A2 2 0 0 1 3 19V5A2 2 0 0 1 5 3Z", filled = true)
    val PictureInPicture = Glyph("M21 9V6a2 2 0 0 0 -2 -2H4a2 2 0 0 0 -2 2v10c0 1.1 .9 2 2 2h4 M14 13H20A2 2 0 0 1 22 15V18A2 2 0 0 1 20 20H14A2 2 0 0 1 12 18V15A2 2 0 0 1 14 13Z")
    val Expand = Glyph("M15 3h6v6 M9 21H3v-6 M21 3l-7 7 M3 21l7-7")
    val SplitStacked = Glyph("M5 3h14a2 2 0 0 1 2 2v14a2 2 0 0 1 -2 2H5a2 2 0 0 1 -2 -2V5a2 2 0 0 1 2 -2Z M3 12h18")
    val SplitSide = Glyph("M3 5a2 2 0 0 1 2 -2h14a2 2 0 0 1 2 2v14a2 2 0 0 1 -2 2H5a2 2 0 0 1 -2 -2Z M12 3v18")
    val SwapPanes = Glyph("M8 3L4 7l4 4 M4 7h16 M16 21l4 -4l-4 -4 M20 17H4")
    val RestorePane = Glyph("M8 3v5a2 2 0 0 1 -2 2H3 M21 8h-5a2 2 0 0 1 -2 -2V3 M3 16v5 M16 21v-5a2 2 0 0 1 2 -2h3")
    val Wallet = Glyph("M21 12V7H5a2 2 0 0 1 0-4h14v4 M3 5v14a2 2 0 0 0 2 2h16v-5 M18 12a2 2 0 0 0 0 4h4v-4Z")
    val QrCode = Glyph("M4 3H7A1 1 0 0 1 8 4V7A1 1 0 0 1 7 8H4A1 1 0 0 1 3 7V4A1 1 0 0 1 4 3Z M17 3H20A1 1 0 0 1 21 4V7A1 1 0 0 1 20 8H17A1 1 0 0 1 16 7V4A1 1 0 0 1 17 3Z M4 16H7A1 1 0 0 1 8 17V20A1 1 0 0 1 7 21H4A1 1 0 0 1 3 20V17A1 1 0 0 1 4 16Z M21 16h-3a2 2 0 0 0 -2 2v3 M21 21v.01 M12 7v3a2 2 0 0 1 -2 2H7 M3 12h.01 M12 3h.01 M12 16v.01 M16 12h1 M21 12v.01 M12 21v-1")
    val TextSize = Glyph("M15 16l2.536 -7.328a1.02 1.02 1 0 1 1.928 0L22 16 M15.697 14h5.606 M2 16l4.039 -9.69a.5 .5 0 0 1 .923 0L11 16 M3.304 13h6.392")
    val Server = Glyph("M4 2H20A2 2 0 0 1 22 4V8A2 2 0 0 1 20 10H4A2 2 0 0 1 2 8V4A2 2 0 0 1 4 2Z M4 14H20A2 2 0 0 1 22 16V20A2 2 0 0 1 20 22H4A2 2 0 0 1 2 20V16A2 2 0 0 1 4 14Z M6 6L6.01 6 M6 18L6.01 18")
    val Filter = Glyph("M10 20a1 1 0 0 0 .553 .895l2 1A1 1 0 0 0 14 21v-7a2 2 0 0 1 .517 -1.341L21.74 4.67A1 1 0 0 0 21 3H3a1 1 0 0 0 -.742 1.67l7.225 7.989A2 2 0 0 1 10 14Z")
    val Upload = Glyph("M12 3v12 M17 8l-5 -5l-5 5 M21 15v4a2 2 0 0 1 -2 2H5a2 2 0 0 1 -2 -2v-4")
    val Info = Glyph("M2 12a10 10 0 1 0 20 0a10 10 0 1 0 -20 0Z M12 16v-4 M12 8h.01")
    val Volume = Glyph("M11 4.702a.705 .705 0 0 0 -1.203 -.498L6.413 7.587A1.4 1.4 0 0 1 5.416 8H3a1 1 0 0 0 -1 1v6a1 1 0 0 0 1 1h2.416a1.4 1.4 0 0 1 .997 .413l3.383 3.384A.705 .705 0 0 0 11 19.298Z M16 9a5 5 0 0 1 0 6 M19.364 18.364a9 9 0 0 0 0 -12.728")
    val AddToHome = Glyph("M5 3H19A2 2 0 0 1 21 5V19A2 2 0 0 1 19 21H5A2 2 0 0 1 3 19V5A2 2 0 0 1 5 3Z M8 12h8 M12 8v8")
    val Fingerprint = Glyph("M12 10a2 2 0 0 0 -2 2c0 1.02 -.1 2.51 -.26 4 M14 13.12c0 2.38 0 6.38 -1 8.88 M17.29 21.02c.12 -.6 .43 -2.3 .5 -3.02 M2 12a10 10 0 0 1 18 -6 M2 16h.01 M21.8 16c.2 -2 .131 -5.354 0 -6 M5 19.5C5.5 18 6 15 6 12a6 6 0 0 1 .34 -2 M8.65 22c.21 -.66 .45 -1.32 .57 -2 M9 6.8a6 6 0 0 1 9 5.2v2")
    val Glass = Glyph("M12 22a7 7 0 0 0 7 -7c0 -2 -1 -3.9 -3 -5.5s-3.5 -4 -4 -6.5c-.5 2.5 -2 4.9 -4 6.5S5 13 5 15a7 7 0 0 0 7 7")
    val Layers = Glyph("M12.83 2.18a2 2 0 0 0 -1.66 0L2.6 6.08a1 1 0 0 0 0 1.83l8.58 3.91a2 2 0 0 0 1.66 0l8.58 -3.9a1 1 0 0 0 0 -1.83Z M2 12a1 1 0 0 0 .58 .91l8.6 3.91a2 2 0 0 0 1.65 0l8.58 -3.9A1 1 0 0 0 22 12 M2 17a1 1 0 0 0 .58 .91l8.6 3.91a2 2 0 0 0 1.65 0l8.58 -3.9A1 1 0 0 0 22 17")
    val Palette = Glyph("M12 22a1 1 0 0 1 0 -20a10 9 0 0 1 10 9a5 5 0 0 1 -5 5h-2.25a1.75 1.75 0 0 0 -1.4 2.8l.3 .4a1.75 1.75 0 0 1 -1.4 2.8Z M13 6.5a0.5 0.5 0 1 0 1 0a0.5 0.5 0 1 0 -1 0Z M17 10.5a0.5 0.5 0 1 0 1 0a0.5 0.5 0 1 0 -1 0Z M6 12.5a0.5 0.5 0 1 0 1 0a0.5 0.5 0 1 0 -1 0Z M8 7.5a0.5 0.5 0 1 0 1 0a0.5 0.5 0 1 0 -1 0Z")
    val Sparkles = Glyph("M11.017 2.814a1 1 0 0 1 1.966 0l1.051 5.558a2 2 0 0 0 1.594 1.594l5.558 1.051a1 1 0 0 1 0 1.966l-5.558 1.051a2 2 0 0 0 -1.594 1.594l-1.051 5.558a1 1 0 0 1 -1.966 0l-1.051 -5.558a2 2 0 0 0 -1.594 -1.594l-5.558 -1.051a1 1 0 0 1 0 -1.966l5.558 -1.051a2 2 0 0 0 1.594 -1.594Z M20 2v4 M22 4h-4 M2 20a2 2 0 1 0 4 0a2 2 0 1 0 -4 0Z")
    val Gauge = Glyph("M12 14l4 -4 M3.34 19a10 10 0 1 1 17.32 0")
    val Moon = Glyph("M20.985 12.486a9 9 0 1 1 -9.473 -9.472c.405 -.022 .617 .46 .402 .803a6 6 0 0 0 8.268 8.268c.344 -.215 .825 -.004 .803 .401")
    val Contrast = Glyph("M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18z M12 3v18")
    val Sun = Glyph("M8 12a4 4 0 1 0 8 0a4 4 0 1 0 -8 0Z M12 2v2 M12 20v2 M4.93 4.93l1.41 1.41 M17.66 17.66l1.41 1.41 M2 12h2 M20 12h2 M6.34 17.66l-1.41 1.41 M19.07 4.93l-1.41 1.41")
    val Reset = Glyph("M3 12a9 9 0 1 0 9 -9a9.75 9.75 0 0 0 -6.74 2.74L3 8 M3 3v5h5")
    val Save = Glyph("M15.2 3a2 2 0 0 1 1.4 .6l3.8 3.8a2 2 0 0 1 .6 1.4V19a2 2 0 0 1 -2 2H5a2 2 0 0 1 -2 -2V5a2 2 0 0 1 2 -2Z M17 21v-7a1 1 0 0 0 -1 -1H8a1 1 0 0 0 -1 1v7 M7 3v4a1 1 0 0 0 1 1h7")
    val Hand = Glyph("M22 14a8 8 0 0 1 -8 8 M18 11v-1a2 2 0 0 0 -2 -2a2 2 0 0 0 -2 2 M14 10V9a2 2 0 0 0 -2 -2a2 2 0 0 0 -2 2v1 M10 9.5V4a2 2 0 0 0 -2 -2a2 2 0 0 0 -2 2v10 M18 11a2 2 0 1 1 4 0v3a8 8 0 0 1 -8 8h-2c-2.8 0 -4.5 -.86 -5.99 -2.34l-3.6 -3.6a2 2 0 0 1 2.83 -2.82L7 15")
    val Zap = Glyph("M15.914 4a1.5 1.5 0 0 0 -2.474 -1.561l-9 9A1.5 1.5 0 0 0 5.5 14h4.002a.5 .5 0 0 1 .471 .666L8.086 20a1.5 1.5 0 0 0 2.475 1.56l9 -9A1.5 1.5 0 0 0 18.5 10h-3.997a.5 .5 0 0 1 -.472 -.667Z")
    val FillUp = Glyph("M7 17V7h10 M17 17L7 7")
    val Clipboard = Glyph("M9 2H15A1 1 0 0 1 16 3V5A1 1 0 0 1 15 6H9A1 1 0 0 1 8 5V3A1 1 0 0 1 9 2Z M16 4h2a2 2 0 0 1 2 2v14a2 2 0 0 1 -2 2H6a2 2 0 0 1 -2 -2V6a2 2 0 0 1 2 -2h2")
    val Clear = Glyph("M2 12a10 10 0 1 0 20 0a10 10 0 1 0 -20 0Z M15 9l-6 6 M9 9l6 6")
    val Offline = Glyph("M12 20h.01 M8.5 16.429a5 5 0 0 1 7 0 M5 12.859a10 10 0 0 1 5.17 -2.69 M19 12.859a10 10 0 0 0 -2.007 -1.523 M2 8.82a15 15 0 0 1 4.177 -2.643 M22 8.82a15 15 0 0 0 -11.288 -3.764 M2 2l20 20")
    val Clock = Glyph("M2 12a10 10 0 1 0 20 0a10 10 0 1 0 -20 0Z M12 6v6l4 2")
    val Image = Glyph("M5 3H19A2 2 0 0 1 21 5V19A2 2 0 0 1 19 21H5A2 2 0 0 1 3 19V5A2 2 0 0 1 5 3Z M7 9a2 2 0 1 0 4 0a2 2 0 1 0 -4 0Z M21 15l-3.086 -3.086a2 2 0 0 0 -2.828 0L6 21")
    val Key = Glyph("M2.586 17.414A2 2 0 0 0 2 18.828V21a1 1 0 0 0 1 1h3a1 1 0 0 0 1 -1v-1a1 1 0 0 1 1 -1h1a1 1 0 0 0 1 -1v-1a1 1 0 0 1 1 -1h.172a2 2 0 0 0 1.414 -.586l.814 -.814a6.5 6.5 0 1 0 -4 -4Z M16 7.5a0.5 0.5 0 1 0 1 0a0.5 0.5 0 1 0 -1 0Z")
    val Camera = Glyph("M13.997 4a2 2 0 0 1 1.76 1.05l.486 .9A2 2 0 0 0 18.003 7H20a2 2 0 0 1 2 2v9a2 2 0 0 1 -2 2H4a2 2 0 0 1 -2 -2V9a2 2 0 0 1 2 -2h1.997a2 2 0 0 0 1.759 -1.048l.489 -.904A2 2 0 0 1 10.004 4Z M9 13a3 3 0 1 0 6 0a3 3 0 1 0 -6 0Z")
    val Mic = Glyph("M12 19v3 M19 10v2a7 7 0 0 1 -14 0v-2 M12 2H12A3 3 0 0 1 15 5V12A3 3 0 0 1 12 15H12A3 3 0 0 1 9 12V5A3 3 0 0 1 12 2Z")
    val Location = Glyph("M20 10c0 4.993 -5.539 10.193 -7.399 11.799a1 1 0 0 1 -1.202 0C9.539 20.193 4 14.993 4 10a8 8 0 0 1 16 0 M9 10a3 3 0 1 0 6 0a3 3 0 1 0 -6 0Z")
    val Film = Glyph("M12.296 3.464l3.02 3.956 M20.2 6L3 11l-.9 -2.4c-.3 -1.1 .3 -2.2 1.3 -2.5l13.5 -4c1.1 -.3 2.2 .3 2.5 1.3Z M3 11h18v8a2 2 0 0 1 -2 2H5a2 2 0 0 1 -2 -2Z M6.18 5.276l3.1 3.899")
    val Bell = Glyph("M10.268 21a2 2 0 0 0 3.464 0 M3.262 15.326A1 1 0 0 0 4 17h16a1 1 0 0 0 .74 -1.673C19.41 13.956 18 12.499 18 8A6 6 0 0 0 6 8c0 4.499 -1.411 5.956 -2.738 7.326")
    val SwipeUp = Glyph("M5 12l7 -7l7 7 M12 19V5")
    val Swipe = Glyph("M8 3L4 7l4 4 M4 7h16 M16 21l4 -4l-4 -4 M20 17H4")
    val Wifi = Glyph("M12 20h.01 M2 8.82a15 15 0 0 1 20 0 M5 12.859a10 10 0 0 1 14 0 M8.5 16.429a5 5 0 0 1 7 0")
    val Cookie = Glyph("M11 17h.01 M11.496 2c.324 -.016 .558 .292 .529 .615a4 4 0 0 0 4.235 4.368a.713 .713 0 0 1 .758 .757a4 4 0 0 0 4.366 4.237c.323 -.03 .63 .204 .614 .527a10 10 0 0 1 -2.915 6.566A1 1 0 1 1 4.93 4.918A10 10 0 0 1 11.496 2 M12 12h.01 M16 16h.01 M16 3h.01 M21 4h.01 M21 8h.01 M7 14h.01 M9 8h.01")
    val Code = Glyph("M16 18l6 -6l-6 -6 M8 6l-6 6l6 6")
    val Puzzle = Glyph("M15.39 4.39a1 1 0 0 0 1.68 -.474a2.5 2.5 0 1 1 3.014 3.015a1 1 0 0 0 -.474 1.68l1.683 1.682a2.414 2.414 0 0 1 0 3.414L19.61 15.39a1 1 0 0 1 -1.68 -.474a2.5 2.5 0 1 0 -3.014 3.015a1 1 0 0 1 .474 1.68l-1.683 1.682a2.414 2.414 0 0 1 -3.414 0L8.61 19.61a1 1 0 0 0 -1.68 .474a2.5 2.5 0 1 1 -3.014 -3.015a1 1 0 0 0 .474 -1.68l-1.683 -1.682a2.414 2.414 0 0 1 0 -3.414L4.39 8.61a1 1 0 0 1 1.68 .474a2.5 2.5 0 1 0 3.014 -3.015a1 1 0 0 1 -.474 -1.68l1.683 -1.682a2.414 2.414 0 0 1 3.414 0Z")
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
