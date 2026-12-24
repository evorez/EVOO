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
 * Whether the page is captured for the glass behind the floating toolbar.
 *
 * A playing video used to switch capture off altogether, which left the panes
 * with nothing to blur and dropped them back to a near-opaque body — a bright
 * slab exactly when the user had asked for clear glass. Capture now stays on
 * during video; [backdropRecordIntervalMs] merely slows its refresh rate.
 */
internal fun shouldCaptureBrowserBackdrop(floating: Boolean, glassCanSample: Boolean): Boolean =
    floating && glassCanSample

/** How often the backdrop capture refreshes; every frame unless a video is playing. */
internal fun backdropRecordIntervalMs(videoPlaying: Boolean): Long =
    if (videoPlaying) VIDEO_CAPTURE_INTERVAL_MS else 0L

/** About ten captures a second: frosted motion stays smooth, the copy cost drops sixfold. */
private const val VIDEO_CAPTURE_INTERVAL_MS = 100L

/**
 * Fits the page to the toolbar floating over its end, without anything drawn behind the
 * toolbar: the page gets room to scroll its end clear of it, and bars the page itself keeps
 * at the bottom (cookie banners, app-like navigation) are raised above it.
 *
 * Returns true for the rest: pages laid out to fill the screen exactly, whose lowest controls
 * could never be scrolled into view. They need to end above the toolbar; what is left below
 * carries on in the page's own colour.
 */
@Composable
internal fun rememberNeedsRoom(
    session: EngineSession?,
    url: String,
    active: Boolean,
    javaScript: Boolean,
    toolbarDp: Float,
    coveredDp: Float,
    widthDp: Float,
    loading: () -> Boolean,
): Boolean {
    var needed by remember(session) { mutableStateOf(false) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val isLoading by rememberUpdatedState(loading)
    LaunchedEffect(session, url, active, javaScript, toolbarDp, coveredDp, widthDp) {
        if (session == null || !active || !javaScript || toolbarDp <= 0f || widthDp <= 0f) return@LaunchedEffect
        // Late banners are common, so keep looking at a relaxed pace while visible.
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var wait = 250L
            var waited = 0L
            while (true) {
                delay(wait)
                waited += wait
                wait = (wait * 2).coerceAtMost(4_000L)
                if (isLoading() && waited < 3_000L) continue
                session.evaluate(fitScript(if (needed) coveredDp else toolbarDp, coveredDp, widthDp, needed)) { result ->
                    if (result == "true" || result == "false") needed = result == "true"
                }
            }
        }
    }
    // Without scripts the page can't be inspected, so it is never covered.
    return needed || !javaScript
}

/**
 * Returns true when the page needs room. [seated] tells the script whether it has it already,
 * so that its viewport ends above the toolbar.
 */
internal fun fitScript(toolbarDp: Float, coveredDp: Float, widthDp: Float, seated: Boolean): String = """
(function(h, covered, w, seated) {
  var body = document.body, root = document.documentElement;
  if (!body || !root) return false;
  var space = Math.ceil(h * innerWidth / w), raise = Math.ceil(covered * innerWidth / w);
  var spaced = document.__evoSpaced === true;

  // Adopted sheets also work on pages whose policy forbids inline styles.
  function css(text) {
    var sheet = document.__evoFit;
    if (!sheet) {
      if (document.adoptedStyleSheets && window.CSSStyleSheet && CSSStyleSheet.prototype.replaceSync) {
        sheet = new CSSStyleSheet();
        document.adoptedStyleSheets = Array.prototype.slice.call(document.adoptedStyleSheets).concat(sheet);
      } else {
        sheet = document.createElement('style');
        (document.head || root).appendChild(sheet);
      }
      document.__evoFit = sheet;
    }
    if (document.__evoFitText === text) return;
    document.__evoFitText = text;
    if (sheet.replaceSync) sheet.replaceSync(text); else sheet.textContent = text;
  }
  function pinned(e) {
    var found = null;
    for (; e && e !== body && e !== root; e = e.parentElement) {
      var position = getComputedStyle(e).position;
      if (position === 'fixed' || position === 'sticky') found = e;
    }
    return found;
  }

  // Looked at first, or a bar hiding below the screen would be found where it was raised to.
  document.querySelectorAll('[data-evo-raised],[data-evo-padded]').forEach(function(e) {
    var raised = e.hasAttribute('data-evo-raised'), box = e.getBoundingClientRect();
    // It went away below the screen, or is no longer a bar: leave it to the page again.
    var gone = box.height === 0 || box.top + (raised ? raise : 0) >= innerHeight || pinned(e) === null;
    if (gone || seated) { e.removeAttribute('data-evo-raised'); e.removeAttribute('data-evo-padded'); }
  });

  // The whole strip the toolbar covers, closely enough to find a round button in it.
  var reached = false, bars = [];
  for (var y = innerHeight - 4; y > innerHeight - (seated ? 8 : space); y -= 26) {
    [0.06, 0.28, 0.5, 0.72, 0.93].forEach(function(x) {
      var e = document.elementFromPoint(innerWidth * x, y);
      if (!e || e === body || e === root) return;
      var bar = pinned(e);
      if (!bar) reached = true; else if (bars.indexOf(bar) < 0) bars.push(bar);
    });
  }

  var full = innerHeight + (seated ? space : 0);
  var content = root.scrollHeight - (spaced && !seated ? space : 0);
  function still(e) { return /hidden|clip/.test(getComputedStyle(e).overflowY); }
  var needs = reached && (content <= full + (seated ? space : 4) || (still(root) || still(body)) && root.clientHeight <= innerHeight + 4 && scrollY === 0);

  if (!needs && !seated) bars.forEach(function(e) {
    if (e.hasAttribute('data-evo-raised') || e.hasAttribute('data-evo-padded')) return;
    var box = e.getBoundingClientRect();
    e.setAttribute(box.height > innerHeight * 0.85 ? 'data-evo-padded' : 'data-evo-raised', '');
  });

  if (needs) {
    bars.forEach(function(e) { e.removeAttribute('data-evo-raised'); e.removeAttribute('data-evo-padded'); });
    document.__evoSpaced = false;
    css('');
  } else {
    // A decorative pseudo-element on the body would be turned into the spacer.
    var last = getComputedStyle(body, '::after');
    var free = spaced || last.content === 'none' || last.position === 'static';
    document.__evoSpaced = free;
    css((free ? 'body::after{content:"";display:block;flex:none;clear:both;height:' + space + 'px}html{scroll-padding-bottom:' + space + 'px}' : '') +
      ('translate' in root.style ? '[data-evo-raised]{translate:0 -' + raise + 'px!important}' : '[data-evo-raised]{margin-bottom:' + raise + 'px!important}') +
      '[data-evo-padded]{box-sizing:border-box!important;padding-bottom:' + raise + 'px!important}');
  }
  return needs;
})($toolbarDp, $coveredDp, $widthDp, $seated)
"""
