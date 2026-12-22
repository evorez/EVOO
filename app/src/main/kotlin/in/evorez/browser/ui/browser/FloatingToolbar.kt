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

/**
 * Whether the floating glass pill would hide something the page can't move out of its
 * way: a bar fixed to the bottom (cookie banners, app-like navigation) or a page that
 * doesn't scroll. Such pages get the toolbar docked below them instead. Pages that do
 * scroll get bottom space, so their end can be scrolled clear of the pill.
 */
@Composable
internal fun rememberDocked(
    session: EngineSession?,
    url: String,
    active: Boolean,
    javaScript: Boolean,
    toolbarDp: Float,
    widthDp: Float,
    loading: () -> Boolean,
): Boolean {
    var docked by remember(session) { mutableStateOf(false) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val isLoading by rememberUpdatedState(loading)
    LaunchedEffect(session, url, active, javaScript, toolbarDp, widthDp) {
        if (session == null || !active || !javaScript || toolbarDp <= 0f || widthDp <= 0f) return@LaunchedEffect
        // Late banners are common, so keep looking at a relaxed pace while visible.
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var wait = 500L
            var waited = 0L
            while (true) {
                delay(wait)
                waited += wait
                wait = (wait * 2).coerceAtMost(4_000L)
                if (isLoading() && waited < 3_000L) continue
                session.evaluate(dockScript(toolbarDp, widthDp, docked)) { result ->
                    if (result == "true" || result == "false") docked = result == "true"
                }
            }
        }
    }
    // Without scripts the page can't be inspected, so never cover it.
    return docked || !javaScript
}

/** Returns true to dock. [docked] tells the script whether the viewport currently excludes the pill. */
internal fun dockScript(toolbarDp: Float, widthDp: Float, docked: Boolean): String = """
(function(h, w, docked) {
  var body = document.body, root = document.documentElement;
  if (!body || !root) return false;
  var space = Math.ceil(h * innerWidth / w), sheet = document.getElementById('__evo_space');
  var full = innerHeight + (docked ? space : 0);
  var content = root.scrollHeight - (sheet && !docked ? space : 0);
  var dock = content <= full + (docked ? space : 4);
  var ys = [innerHeight - 4, innerHeight - space / 2, innerHeight - space + 4];
  var xs = [innerWidth * 0.08, innerWidth * 0.5, innerWidth * 0.92];
  for (var i = 0; !dock && i < ys.length; i++) {
    for (var j = 0; !dock && j < xs.length; j++) {
      for (var e = document.elementFromPoint(xs[j], ys[i]); e && e !== body && e !== root; e = e.parentElement) {
        var position = getComputedStyle(e).position;
        if (position === 'fixed' || (position === 'sticky' && e.getBoundingClientRect().bottom > innerHeight - space)) {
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
      (document.head || root).appendChild(sheet);
    }
    var css = 'body::after{content:"";display:block;flex:none;clear:both;height:' + space + 'px}';
    if (sheet.textContent !== css) sheet.textContent = css;
  }
  return dock;
})($toolbarDp, $widthDp, $docked)
"""
