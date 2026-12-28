package `in`.evorez.browser.design

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.ParentDataModifier
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/** The card colour of grouped lists: solid on a screen, translucent on glass. Null follows the theme. */
val LocalCardColor = compositionLocalOf<Color?> { null }

internal val CARD_CORNER = 24.dp

/** How far cards stand in from the edges of the screen. */
val CARD_MARGIN = 16.dp

/** Marks a row of a [GroupedList]; the line above the next row starts [separatorInset] from its left. */
private class CellData(val separatorInset: Dp) : ParentDataModifier {
    override fun Density.modifyParentData(parentData: Any?): Any = this@CellData
}

fun Modifier.cell(separatorInset: Dp = 16.dp): Modifier = then(CellData(separatorInset))

/** One card behind neighbouring rows: where it starts and ends, and the lines across it. */
private data class Card(val top: Int, val bottom: Int, val lines: List<Pair<Int, Int>>)

/**
 * A column that gathers neighbouring rows ([Modifier.cell]) into rounded, inset cards with hairlines
 * between them. Headers, notes and anything else stay on the background and end the card above.
 */
@Composable
fun GroupedList(modifier: Modifier = Modifier, margin: Dp = CARD_MARGIN, content: @Composable () -> Unit) {
    val color = LocalCardColor.current ?: Evo.colors.surface
    val separator = Evo.colors.separator
    val outline = Evo.colors.outline
    val corner = Evo.glass.corner(CARD_CORNER)
    // Presses highlight a whole row, so the outer rows follow the card's corners.
    val shapes = remember(corner) {
        Triple(
            RoundedCornerShape(topStart = corner, topEnd = corner),
            RoundedCornerShape(bottomStart = corner, bottomEnd = corner),
            RoundedCornerShape(corner),
        )
    }
    var cards by remember { mutableStateOf(emptyList<Card>()) }
    Layout(
        content,
        modifier.fillMaxWidth().drawBehind {
            val inset = margin.toPx()
            for (card in cards) {
                drawRoundRect(
                    color, Offset(inset, card.top.toFloat()), Size(size.width - inset * 2, (card.bottom - card.top).toFloat()),
                    CornerRadius(corner.toPx()),
                )
                cardOutline(Offset(inset, card.top.toFloat()), Size(size.width - inset * 2, (card.bottom - card.top).toFloat()), corner.toPx(), corner.toPx(), outline)
                for ((y, start) in card.lines) hairline(separator, y.toFloat(), inset + start, size.width - inset - HAIRLINE_END.toPx())
            }
        },
    ) { measurables, constraints ->
        val inset = margin.roundToPx()
        val wide = constraints.copy(minWidth = 0, minHeight = 0)
        val narrow = wide.copy(maxWidth = (constraints.maxWidth - inset * 2).coerceAtLeast(0))
        // A closed dialog leaves an empty node behind, which must not split a card in two.
        val children = measurables.map { it.parentData as? CellData to it.measure(if (it.parentData is CellData) narrow else wide) }
            .filter { (_, placeable) -> placeable.height > 0 }
        val tops = IntArray(children.size)
        var y = 0
        val found = ArrayList<Card>()
        var start = -1
        var lines = ArrayList<Pair<Int, Int>>()
        for ((index, child) in children.withIndex()) {
            val (cell, placeable) = child
            tops[index] = y
            if (cell != null) {
                if (start < 0) start = y else lines.add(y to (children[index - 1].first?.separatorInset?.roundToPx() ?: 0))
            } else if (start >= 0) {
                found.add(Card(start, y, lines))
                start = -1
                lines = ArrayList()
            }
            y += placeable.height
        }
        if (start >= 0) found.add(Card(start, y, lines))
        cards = found
        layout(constraints.maxWidth, y.coerceAtLeast(constraints.minHeight)) {
            for ((index, child) in children.withIndex()) {
                val (cell, placeable) = child
                if (cell == null) {
                    placeable.placeRelative(0, tops[index])
                    continue
                }
                val first = children.getOrNull(index - 1)?.first == null
                val last = children.getOrNull(index + 1)?.first == null
                if (!first && !last) {
                    placeable.placeRelative(inset, tops[index])
                } else {
                    placeable.placeRelativeWithLayer(inset, tops[index]) {
                        clip = true
                        shape = if (first && last) shapes.third else if (first) shapes.first else shapes.second
                    }
                }
            }
        }
    }
}

private val HAIRLINE_END = 16.dp

private fun DrawScope.hairline(color: Color, y: Float, start: Float, end: Float) {
    val (from, to) = if (layoutDirection == LayoutDirection.Ltr) start to end else size.width - end to size.width - start
    drawLine(color, Offset(from, y), Offset(to, y), strokeWidth = 0.7.dp.toPx())
}

/** Card boundary hairline weight/alpha (EVO-15): a subtle outline, never a box. */
private val CARD_OUTLINE_WIDTH = 0.7.dp
private const val CARD_OUTLINE_ALPHA = 0.65f

/**
 * Strokes a rounded-rectangle boundary inside [bounds] with possibly different
 * top/bottom corner radii (a middle row of a card is square). The stroke is
 * centred just inside the fill edge so cards read as distinct surfaces
 * without a heavy frame.
 */
private fun DrawScope.cardOutline(origin: Offset, bounds: Size, topRadius: Float, bottomRadius: Float, color: Color) {
    val widthPx = CARD_OUTLINE_WIDTH.toPx()
    val inset = widthPx * 0.5f + 0.5f
    val left = origin.x + inset
    val top = origin.y + inset
    val right = origin.x + bounds.width - inset
    val bottom = origin.y + bounds.height - inset
    val rt = (topRadius - inset).coerceIn(0f, (right - left) / 2f)
    val rb = (bottomRadius - inset).coerceIn(0f, (right - left) / 2f)
    val path = Path().apply {
        moveTo(left + rt, top)
        lineTo(right - rt, top)
        arcTo(Rect(right - 2 * rt, top, right, top + 2 * rt), -90f, 90f, false)
        lineTo(right, bottom - rb)
        arcTo(Rect(right - 2 * rb, bottom - 2 * rb, right, bottom), 0f, 90f, false)
        lineTo(left + rb, bottom)
        arcTo(Rect(left, bottom - 2 * rb, left + 2 * rb, bottom), 90f, 90f, false)
        lineTo(left, top + rt)
        arcTo(Rect(left, top, left + 2 * rt, top + 2 * rt), 180f, 90f, false)
        close()
    }
    drawPath(path, color, style = Stroke(width = widthPx), alpha = CARD_OUTLINE_ALPHA)
}

/** Ends a card without a header, so the next rows start another one. */
@Composable
fun GroupBreak(height: Dp = 20.dp) {
    Spacer(Modifier.height(height))
}

/** One row of a card in a lazy list, which composes its rows one by one. */
@Composable
fun GroupedItem(
    index: Int,
    count: Int,
    modifier: Modifier = Modifier,
    separatorInset: Dp = 16.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    val corner = Evo.glass.corner(CARD_CORNER)
    val top = if (index == 0) corner else 0.dp
    val bottom = if (index == count - 1) corner else 0.dp
    val separator = Evo.colors.separator
    val outline = Evo.colors.outline
    Box(
        modifier
            .padding(horizontal = CARD_MARGIN)
            .fillMaxWidth()
            .clip(RoundedCornerShape(top, top, bottom, bottom))
            .background(LocalCardColor.current ?: Evo.colors.surface)
            .drawBehind {
                cardOutline(Offset.Zero, size, top.toPx(), bottom.toPx(), outline)
                if (index > 0) hairline(separator, 0f, separatorInset.toPx(), size.width - HAIRLINE_END.toPx())
            },
        content = content,
    )
}

/** Room below a list, so its last row clears the navigation bar. */
@Composable
fun listPadding(top: Dp = 4.dp): PaddingValues =
    PaddingValues(top = top, bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 28.dp)
