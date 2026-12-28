package `in`.evorez.browser.ui.browser

import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import `in`.evorez.browser.browser.BrowserViewModel
import `in`.evorez.browser.design.Evo
import `in`.evorez.browser.engine.EngineSession
import kotlin.math.abs

/**
 * Hosts an engine view, moving it between frames when its pane or tab changes.
 * The view itself is never recreated: reparenting keeps the page, its scroll
 * position and its history alive across tab switches, pane swaps and resizes.
 */
@Composable
internal fun WebContent(session: EngineSession?, vm: BrowserViewModel, edgeSwipe: Boolean, modifier: Modifier = Modifier.fillMaxSize()) {
    val pageBg = Evo.colors.background
    AndroidView(
        factory = { context -> FrameLayout(context) },
        update = { frame ->
            val view = session?.view
            // Pages paint over this; matching the theme keeps loads from flashing white.
            if (view != null) view.setBackgroundColor(pageBg.toArgb())
            if (view == null) {
                frame.removeAllViews()
            } else if (view.parent !== frame) {
                (view.parent as? ViewGroup)?.removeView(view)
                frame.removeAllViews()
                frame.addView(view, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            }
        },
        onRelease = { it.removeAllViews() },
        // Observes edge swipes without consuming them, for devices using button navigation.
        modifier = modifier.pointerInput(edgeSwipe) {
            if (!edgeSwipe) return@pointerInput
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val edge = 20.dp.toPx()
                val fromLeft = down.position.x < edge
                val fromRight = down.position.x > size.width - edge
                if (!fromLeft && !fromRight) return@awaitEachGesture
                var last = down.position
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (event.changes.size > 1) return@awaitEachGesture
                    last = change.position
                    if (!change.pressed) break
                }
                val dx = last.x - down.position.x
                val dy = last.y - down.position.y
                if (abs(dx) > 96.dp.toPx() && abs(dy) < abs(dx) / 2) {
                    if (fromLeft && dx > 0 && vm.canGoBackInTab) vm.goBack()
                    if (fromRight && dx < 0) vm.goForward()
                }
            }
        },
    )
}
