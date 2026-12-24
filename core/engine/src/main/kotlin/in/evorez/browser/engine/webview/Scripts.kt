package `in`.evorez.browser.engine.webview

import org.json.JSONObject

/** Small, self-contained page scripts. None of them expose native capabilities. */
internal object Scripts {
    const val MEDIA_BRIDGE = "__evoMedia"

    /**
     * Reports HTML5 media events and accepts play/pause/rate/seek commands. The bridge
     * is a one-way string channel; the native side treats every message as untrusted.
     */
    val mediaHooks = """
        (function(){
          if (window.__evoMediaHooked || typeof $MEDIA_BRIDGE === 'undefined') return;
          window.__evoMediaHooked = true;
          var current = null;
          function report(e) {
            var m = e.target;
            if (!(m instanceof HTMLMediaElement)) return;
            if (e.type === 'play' || e.type === 'playing') current = m;
            if (current !== m && !m.paused) current = m;
            if (current !== m) return;
            try {
              $MEDIA_BRIDGE.postMessage(JSON.stringify({
                playing: !m.paused && !m.ended,
                video: m.tagName === 'VIDEO',
                width: m.videoWidth || 0, height: m.videoHeight || 0,
                muted: !!(m.muted || m.volume === 0),
                title: (window === window.top ? document.title : '').slice(0, 200)
              }));
            } catch (_) {}
          }
          ['play','playing','pause','ended','emptied','volumechange','resize','loadedmetadata','loadeddata','canplay']
            .forEach(function(n){ document.addEventListener(n, report, true); });
          // Scroll reporting for the toolbar's shrink-on-scroll: the WebView's own
          // scroll events only fire for the outer scroller, so pages that scroll a
          // nested container (feeds, app-like pages) would never tuck the toolbar
          // away. Capture phase hears those too; the native side prefers this when
          // it is flowing and falls back to its own listener when it is not.
          var lastScroll = new Map();
          var scrollQueued = false;
          var scrollTarget = null;
          window.addEventListener('scroll', function(e){
            scrollTarget = e.target;
            if (scrollQueued) return;
            scrollQueued = true;
            requestAnimationFrame(function(){
              scrollQueued = false;
              var t = scrollTarget;
              var y = (t === document || t === window) ? window.scrollY : t.scrollTop;
              if (typeof y !== 'number') return;
              var last = lastScroll.get(t);
              if (last === undefined) last = y;
              lastScroll.set(t, y);
              var d = Math.round(y - last);
              if (d !== 0) {
                try {
                  $MEDIA_BRIDGE.postMessage(JSON.stringify({scrollY: Math.round(y), scrollDelta: d}));
                } catch (_) {}
              }
            });
          }, true);
          var changed = [];
          function style(e, properties) {
            changed.push([e, e.getAttribute('style')]);
            for (var name in properties) e.style.setProperty(name, properties[name], 'important');
          }
          function videoOnly(on) {
            while (changed.length) {
              var past = changed.pop();
              if (past[1] === null) past[0].removeAttribute('style'); else past[0].setAttribute('style', past[1]);
            }
            var v = current && current.tagName === 'VIDEO' && current.isConnected ? current : null;
            if (on && (!v || v.paused)) {
              // The tracked element went away or paused: fall back to the largest video on show.
              var best = null, area = 0;
              document.querySelectorAll('video').forEach(function(x) {
                if (!x.isConnected) return;
                var r = x.getBoundingClientRect(), a = r.width * r.height * (x.paused ? 0.5 : 1);
                if (a > area) { area = a; best = x; }
              });
              if (best) v = best;
            }
            if (!on || !v) return;
            // Ancestors that move or clip their contents would hold the video in place.
            for (var e = v.parentElement; e; e = e.parentElement) {
              style(e, {visibility: 'hidden', transform: 'none', translate: 'none', scale: 'none', rotate: 'none', filter: 'none',
                'backdrop-filter': 'none', perspective: 'none', contain: 'none', 'container-type': 'normal', 'will-change': 'auto',
                'clip-path': 'none', mask: 'none', opacity: '1', overflow: 'visible', animation: 'none', transition: 'none'});
            }
            style(document.documentElement, {overflow: 'hidden', background: '#000'});
            style(v, {visibility: 'visible', position: 'fixed', top: '0', left: '0', right: '0', bottom: '0', width: '100vw', height: '100vh',
              'min-width': '0', 'min-height': '0', 'max-width': 'none', 'max-height': 'none', margin: '0', padding: '0', border: '0',
              transform: 'none', 'object-fit': 'contain', opacity: '1', 'z-index': '2147483647', background: '#000', 'border-radius': '0',
              transition: 'none', animation: 'none'});
          }
          $MEDIA_BRIDGE.onmessage = function(event) {
            var parts = String(event.data).split(':');
            if (parts[0] === 'only') return videoOnly(parts[1] === '1');
            var m = current || document.querySelector('video,audio');
            if (!m) return;
            if (parts[0] === 'play') m.play();
            else if (parts[0] === 'pause') m.pause();
            else if (parts[0] === 'rate') m.playbackRate = Math.min(4, Math.max(0.25, parseFloat(parts[1]) || 1));
            else if (parts[0] === 'seek') m.currentTime = Math.max(0, m.currentTime + (parseFloat(parts[1]) || 0));
          };
        })();
    """.trimIndent()

    /**
     * Fills the page with the frame that plays the video, which fills that frame in turn. The
     * page can't ask for this itself, or an advert's frame could cover it.
     */
    fun frameOnly(origin: String) = """(function(origin){
      if (window.__evoFrame) return;
      var best = null, area = 0;
      document.querySelectorAll('iframe').forEach(function(f){
        var box = f.getBoundingClientRect(), from = '';
        try { from = new URL(f.src, location.href).origin; } catch (_) {}
        var size = box.width * box.height * (from === origin ? 1000 : 1);
        if (size > area) { area = size; best = f; }
      });
      if (!best) return;
      var changed = [];
      function style(e, properties) {
        changed.push([e, e.getAttribute('style')]);
        for (var name in properties) e.style.setProperty(name, properties[name], 'important');
      }
      for (var e = best.parentElement; e; e = e.parentElement) {
        style(e, {visibility: 'hidden', transform: 'none', translate: 'none', scale: 'none', rotate: 'none', filter: 'none',
          'backdrop-filter': 'none', perspective: 'none', contain: 'none', 'container-type': 'normal', 'will-change': 'auto',
          'clip-path': 'none', mask: 'none', opacity: '1', overflow: 'visible', animation: 'none', transition: 'none'});
      }
      style(document.documentElement, {overflow: 'hidden', background: '#000'});
      style(best, {visibility: 'visible', position: 'fixed', top: '0', left: '0', width: '100vw', height: '100vh', 'min-width': '0',
        'min-height': '0', 'max-width': 'none', 'max-height': 'none', margin: '0', padding: '0', border: '0', transform: 'none',
        'z-index': '2147483647', background: '#000', transition: 'none', animation: 'none'});
      window.__evoFrame = function() {
        while (changed.length) {
          var past = changed.pop();
          if (past[1] === null) past[0].removeAttribute('style'); else past[0].setAttribute('style', past[1]);
        }
        delete window.__evoFrame;
      };
    })(${JSONObject.quote(origin)})"""

    const val FRAME_BACK = "window.__evoFrame && window.__evoFrame()"

    /**
     * Entering picture-in-picture: stretch every video to fill the small window.
     * Previous inline styles are kept on [window.__evoPipAll] so leaving the
     * small window can put the page back exactly as it was.
     */
    const val PIP_ALL_ON = """
        (function(){
          if (window.__evoPipAll) return;
          var changed = [];
          document.querySelectorAll('video').forEach(function(v){
            changed.push([v, v.getAttribute('style')]);
            v.style.setProperty('width', '100vw', 'important');
            v.style.setProperty('height', '100vh', 'important');
            v.style.setProperty('object-fit', 'contain', 'important');
          });
          if (changed.length) window.__evoPipAll = changed;
        })()
    """

    /** Leaving picture-in-picture: undo [PIP_ALL_ON]. */
    const val PIP_ALL_OFF = """
        (function(){
          var changed = window.__evoPipAll;
          if (!changed) return;
          while (changed.length) {
            var past = changed.pop();
            if (past[1] === null) past[0].removeAttribute('style'); else past[0].setAttribute('style', past[1]);
          }
          delete window.__evoPipAll;
        })()
    """

    /**
     * The colours the page shows along its top and bottom edges, as "top|bottom". An edge that
     * shows a picture is left empty, except that the top then falls back on the page's theme-color.
     */
    const val EDGE_COLORS = """(function(){
      function solid(c) {
        var alpha = /^rgba\((?:[^,]+,){3}\s*([\d.]+)\)$/.exec(c);
        return c && c !== 'transparent' && (!alpha || parseFloat(alpha[1]) >= 0.5);
      }
      var root = document.documentElement;
      if (!root) return '|';
      // At both sides, where a bar across the page is found but not a button inside one.
      function at(y) {
        var left = seen(3, y);
        return left === seen(innerWidth - 4, y) ? left : seen(innerWidth / 2, y);
      }
      function seen(x, y) {
        for (var e = document.elementFromPoint(x, y); e; e = e === root ? null : e.parentElement || root) {
          if (/^(IMG|VIDEO|CANVAS|IFRAME|PICTURE|EMBED|OBJECT)$/.test(e.tagName)) return '';
          var style = getComputedStyle(e);
          if (solid(style.backgroundColor)) return style.backgroundColor;
          if (style.backgroundImage !== 'none') return '';
          // What the body is painted with covers its margins as well, where it isn't the one touched.
          if (e === root && document.body && (style = getComputedStyle(document.body)) &&
            (style.backgroundImage !== 'none' || solid(style.backgroundColor))) {
            return solid(style.backgroundColor) ? style.backgroundColor : '';
          }
        }
        return getComputedStyle(root).colorScheme.indexOf('dark') === 0 ? 'rgb(18, 18, 18)' : 'rgb(255, 255, 255)';
      }
      var top = at(1);
      var metas = top ? [] : document.querySelectorAll('meta[name="theme-color"]');
      for (var i = 0; i < metas.length && !top; i++) {
        var media = metas[i].getAttribute('media');
        if (!media || matchMedia(media).matches) top = metas[i].content;
      }
      return top + '|' + at(innerHeight - 24);
    })()"""
}
