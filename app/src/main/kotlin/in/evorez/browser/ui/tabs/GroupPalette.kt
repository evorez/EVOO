package `in`.evorez.browser.ui.tabs

import androidx.compose.ui.graphics.Color

/** Colours a tab group can carry, shared by the tab overview and the group strip on the browser screen. */
val TabGroupColors = listOf(
    Color(0xFF4F7DF3),
    Color(0xFF9B6BE8),
    Color(0xFFE05C6E),
    Color(0xFF2FAE7A),
    Color(0xFFD59A2A),
    Color(0xFF2BA7B8),
    Color(0xFFE07A3F),
    Color(0xFF7C8494),
)

val TabGroupColorNames = listOf("Blue", "Violet", "Red", "Green", "Amber", "Teal", "Orange", "Grey")

fun tabGroupColor(index: Int): Color = TabGroupColors[index.mod(TabGroupColors.size)]
