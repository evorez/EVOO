package `in`.evorez.browser.ui.browser

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import `in`.evorez.browser.engine.EngineSession
import kotlinx.coroutines.delay

/** Avoid sampling video frames into the glass effect while the WebView is actively playing. */
internal fun shouldCaptureBrowserBackdrop(
    floating: Boolean,
    panelVisible: Boolean,
    glassCanSample: Boolean,
    videoPlaying: Boolean,
): Boolean = (floating || panelVisible) && glassCanSample && !videoPlaying

/**
 * Whether the floating glass pill would hide something the page can't move out of its
 * way: a bar fixed to the pill's edge (cookie banners, site headers, app-like navigation)
 * or a page that doesn't scroll. Such pages get the addressBar docked beside them instead.
 * Pages that do scroll get space at that edge, so their end can be scrolled clear of the
 * pill. With [floatOver] the pill never docks, but the space is still added.
 */
@Composable
internal fun rememberDocked(
    session: EngineSession?,
    url: String,
    active: Boolean,
    javaScript: Boolean,
    addressBarDp: Float,
    widthDp: Float,
    top: Boolean,
    floatOver: Boolean,
    loading: () -> Boolean,
): Boolean {
    var docked by remember(session) { mutableStateOf(false) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val isLoading by rememberUpdatedState(loading)
    LaunchedEffect(session, url, active, javaScript, addressBarDp, widthDp, top, floatOver) {
        if (session == null || !active || !javaScript || addressBarDp <= 0f || widthDp <= 0f) return@LaunchedEffect
        // Late banners are common, so keep looking at a relaxed pace while visible.
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var wait = 500L
            var waited = 0L
            while (true) {
                delay(wait)
                waited += wait
                wait = (wait * 2).coerceAtMost(4_000L)
                if (isLoading() && waited < 3_000L) continue
                session.evaluate(dockScript(addressBarDp, widthDp, docked, top, floatOver)) { result ->
                    if (result == "true" || result == "false") docked = result == "true"
                }
            }
        }
    }
    // Without scripts the page can't be inspected, so it is never covered unless asked.
    return !floatOver && (docked || !javaScript)
}

/**
 * Returns true to dock. [docked] tells the script whether the viewport currently excludes
 * the pill, [top] which edge it floats at.
 */
internal fun dockScript(addressBarDp: Float, widthDp: Float, docked: Boolean, top: Boolean, floatOver: Boolean): String = """
(function(h, w, docked, top, over) {
  var body = document.body, root = document.documentElement;
  if (!body || !root) return false;
  var space = Math.ceil(h * innerWidth / w), sheet = document.getElementById('__evo_space');
  var edge = top ? '::before' : '::after';
  if (sheet && sheet.getAttribute('data-edge') !== edge) {
    sheet.parentNode.removeChild(sheet);
    sheet = null;
  }
  var full = innerHeight + (docked ? space : 0);
  var content = root.scrollHeight - (sheet && !docked ? space : 0);
  var dock = !over && content <= full + (docked ? space : 4);
  if (!over && !dock && !sheet) {
    // A decorative pseudo-element on the body would be turned into the spacer.
    var pseudo = getComputedStyle(body, edge);
    if (pseudo.content !== 'none' && pseudo.position !== 'static') dock = true;
    // Space above the content can't be added to a row or a grid.
    var layout = getComputedStyle(body);
    if (top && (layout.display.indexOf('grid') >= 0 ||
        (layout.display.indexOf('flex') >= 0 && layout.flexDirection.indexOf('row') === 0))) dock = true;
  }
  var ys = top ? [4, space / 2, space - 4, space + 8] : [innerHeight - 4, innerHeight - space / 2, innerHeight - space + 4];
  var xs = [innerWidth * 0.08, innerWidth * 0.5, innerWidth * 0.92];
  for (var i = 0; !over && !dock && i < ys.length; i++) {
    for (var j = 0; !dock && j < xs.length; j++) {
      for (var e = document.elementFromPoint(xs[j], ys[i]); e && e !== body && e !== root; e = e.parentElement) {
        var position = getComputedStyle(e).position;
        var box = e.getBoundingClientRect();
        if (position === 'fixed' || (position === 'sticky' && (top ? box.top < space + 8 : box.bottom > innerHeight - space))) {
          dock = true;
          break;
        }
      }
    }
  }
  if (dock) {
    if (sheet) sheet.parentNode.removeChild(sheet);
  } else {
    if (!sheet) {
      sheet = document.createElement('style');
      sheet.id = '__evo_space';
      sheet.setAttribute('data-edge', edge);
      (document.head || root).appendChild(sheet);
    }
    var css = 'body' + edge + '{content:"";display:block;flex:none;clear:both;height:' + space + 'px}' +
      'html{scroll-padding-' + (top ? 'top' : 'bottom') + ':' + space + 'px}';
    if (sheet.textContent !== css) sheet.textContent = css;
  }
  return dock;
})($addressBarDp, $widthDp, $docked, $top, $floatOver)
"""
