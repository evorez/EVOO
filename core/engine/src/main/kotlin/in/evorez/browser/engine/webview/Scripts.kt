package `in`.evorez.browser.engine.webview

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
            var rect = null;
            try {
              var b = m.getBoundingClientRect();
              if (b.width > 0 && b.height > 0) rect = [b.left + window.scrollX, b.top + window.scrollY, b.width, b.height];
            } catch (_) {}
            try {
              $MEDIA_BRIDGE.postMessage(JSON.stringify({
                playing: !m.paused && !m.ended,
                video: m.tagName === 'VIDEO',
                width: m.videoWidth || 0, height: m.videoHeight || 0,
                muted: !!(m.muted || m.volume === 0),
                rect: rect,
                vw: document.documentElement.clientWidth || 0,
                title: (window === window.top ? document.title : '').slice(0, 200)
              }));
            } catch (_) {}
          }
          ['play','playing','pause','ended','emptied','volumechange','resize','loadedmetadata']
            .forEach(function(n){ document.addEventListener(n, report, true); });
          window.addEventListener('resize', function(){ if (current) report({ type: 'resize', target: current }); });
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
