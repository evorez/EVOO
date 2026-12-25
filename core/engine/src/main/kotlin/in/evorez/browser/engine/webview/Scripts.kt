package `in`.evorez.browser.engine.webview

/** Small, self-contained page scripts. None of them expose native capabilities. */
internal object Scripts {
    const val MEDIA_BRIDGE = "__evoMedia"
    const val SELECTION_BRIDGE = "__evoSelection"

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
          ['play','playing','pause','ended','emptied','volumechange','resize','loadedmetadata']
            .forEach(function(n){ document.addEventListener(n, report, true); });
          $MEDIA_BRIDGE.onmessage = function(event) {
            var m = current || document.querySelector('video,audio');
            if (!m) return;
            var parts = String(event.data).split(':');
            if (parts[0] === 'play') m.play();
            else if (parts[0] === 'pause') m.pause();
            else if (parts[0] === 'rate') m.playbackRate = Math.min(4, Math.max(0.25, parseFloat(parts[1]) || 1));
            else if (parts[0] === 'seek') m.currentTime = Math.max(0, m.currentTime + (parseFloat(parts[1]) || 0));
          };
        })();
    """.trimIndent()

    /**
     * Reports text selection (its first rect and whether it sits in an editable field)
     * whenever it changes. The native side draws EVO's own selection menu from this.
     */
    val selectionWatcher = """
        (function(){
          if (window.__evoSelectionHooked || typeof $SELECTION_BRIDGE === 'undefined') return;
          window.__evoSelectionHooked = true;
          var timer = null;
          function editableOf(node){
            if (!node) return false;
            var el = node.nodeType === 3 ? node.parentElement : node;
            if (!el) return false;
            if (el.isContentEditable) return true;
            return !!(el.closest && el.closest('input,textarea'));
          }
          function report(){
            var info = { active: false, vw: window.innerWidth || 0, vh: window.innerHeight || 0 };
            try {
              var ae = document.activeElement;
              if (ae && (ae.tagName === 'INPUT' || ae.tagName === 'TEXTAREA') &&
                  typeof ae.selectionStart === 'number' && ae.selectionStart !== ae.selectionEnd) {
                var fieldRects = ae.getClientRects();
                var fieldRect = fieldRects.length ? fieldRects[0] : ae.getBoundingClientRect();
                if (fieldRect && (fieldRect.width > 0 || fieldRect.height > 0)) {
                  info = { active: true, x: fieldRect.x, y: fieldRect.y, w: fieldRect.width, h: fieldRect.height, editable: true, vw: info.vw, vh: info.vh };
                }
              } else {
                var s = window.getSelection();
                if (s && s.rangeCount > 0 && !s.isCollapsed) {
                  var range = s.getRangeAt(0);
                  var rects = range.getClientRects();
                  var rect = rects.length ? rects[0] : range.getBoundingClientRect();
                  if (rect && (rect.width > 0 || rect.height > 0)) {
                    info = { active: true, x: rect.x, y: rect.y, w: rect.width, h: rect.height, editable: editableOf(s.anchorNode), vw: info.vw, vh: info.vh };
                  }
                }
              }
            } catch (_) {}
            try { $SELECTION_BRIDGE.postMessage(JSON.stringify(info)); } catch (_) {}
          }
          function schedule(){ if (timer) clearTimeout(timer); timer = setTimeout(report, 50); }
          document.addEventListener('selectionchange', schedule);
          document.addEventListener('keyup', schedule);
          document.addEventListener('mouseup', schedule);
        })();
    """.trimIndent()

    /** The page's advertised theme colour, else its body background. */
    const val THEME_COLOR = """(function(){
      var metas = document.querySelectorAll('meta[name="theme-color"]');
      for (var i = 0; i < metas.length; i++) {
        var media = metas[i].getAttribute('media');
        if (!media || window.matchMedia(media).matches) return metas[i].content;
      }
      var el = document.body || document.documentElement;
      var c = el ? getComputedStyle(el).backgroundColor : '';
      if (!c || c === 'transparent' || c === 'rgba(0, 0, 0, 0)') c = getComputedStyle(document.documentElement).backgroundColor;
      return c;
    })()"""
}
