package `in`.evorez.browser.ui.browser

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import `in`.evorez.browser.browser.BrowserViewModel
import `in`.evorez.browser.design.Backdrop
import `in`.evorez.browser.design.Evo
import `in`.evorez.browser.design.GlassSurface

/**
 * EVO's own text-selection menu, in place of the platform floating toolbar: a glass
 * capsule floating just over the selection — Cut and Paste only where text can be
 * edited, Copy and Select all always. Tapping anywhere else dismisses it.
 */
@Composable
internal fun SelectionCapsule(vm: BrowserViewModel, backdrop: Backdrop?) {
    val selection = vm.selectionUi ?: return
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxSize().testTag("selection-capsule")) {
        Box(
            Modifier.fillMaxSize()
                .clickable(interactionSource = null, indication = null, onClickLabel = "Dismiss selection") { vm.dismissSelection() },
        )
        val widthPx = with(density) { 272.dp.toPx() }
        val heightPx = with(density) { 44.dp.toPx() }
        val gapPx = with(density) { 8.dp.toPx() }
        val marginPx = with(density) { 8.dp.toPx() }
        val thresholdPx = with(density) { 16.dp.toPx() }
        val centerX = selection.x + selection.width / 2f
        val left = (centerX - widthPx / 2f)
            .coerceIn(marginPx, (constraints.maxWidth - widthPx - marginPx).coerceAtLeast(marginPx))
        val top = if (selection.y > heightPx + gapPx + thresholdPx) {
            selection.y - heightPx - gapPx
        } else {
            selection.y + selection.height + gapPx
        }
        GlassSurface(
            Modifier
                .offset { IntOffset(left.roundToInt(), top.roundToInt()) }
                .width(272.dp)
                .height(44.dp),
            cornerRadius = 999.dp,
            backdrop = backdrop,
            minFill = floatingFill(true, backdrop),
        ) {
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                if (selection.editable) CapsuleButton("Cut") { vm.selectionCut() }
                CapsuleButton("Copy") { vm.selectionCopy() }
                if (selection.editable) CapsuleButton("Paste") { vm.selectionPaste() }
                CapsuleButton("Select all") { vm.selectionSelectAll() }
            }
        }
    }
}

@Composable
private fun RowScope.CapsuleButton(label: String, onClick: () -> Unit) {
    Box(
        Modifier
            .weight(1f)
            .fillMaxHeight()
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = Evo.type.caption, color = Evo.colors.text, maxLines = 1)
    }
}
