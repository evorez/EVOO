package `in`.evorez.browser.blocking

import `in`.evorez.browser.blocker.FilterListCatalog

/**
 * Shield 2.0 early JavaScript layer: a document-start guard that rejects
 * fetch/XHR/sendBeacon/WebSocket calls to known advertising and tracking
 * hosts before they leave the page.
 *
 * Design constraints (deliberate):
 * - No native bridge on the request path. The original EVO asked a
 *   synchronous @JavascriptInterface per URL; that is slow on allowed
 *   requests and widens the page's attack surface. Instead the guard
 *   carries a compact host-suffix set derived from the bundled sources
 *   (baselines + VIA) and decides locally in JS.
 * - Pass-through by default: allowed calls invoke the originals untouched.
 * - The native network layer (shouldInterceptRequest + error-stream
 *   responses) remains the authoritative backstop for everything this
 *   compact set does not cover (downloaded-list hosts, path rules with
 *   options, service-worker fetches go through the SW interceptor).
 * - Exempt hosts (login/app surfaces that break when fetch is filtered)
 *   and shield-disabled sites (allowlist / per-site off, passed in by the
 *   caller) skip the guard entirely.
 * - Document-start scripts may run in an isolated world where hooking
 *   window.fetch would not affect the page: the wrapper therefore also
 *   injects a page-world copy via a script element (the DOM is shared).
 *   Each world guards itself with window.__evoShieldGuard, so the hook
 *   is installed at most once per document.
 */
object ShieldGuard {
    private const val MAX_HOSTS = 8192
    private const val MAX_PATHS = 512

    private val exemptHosts = listOf(
        "github.com", "githubassets.com", "githubusercontent.com",
        "admob.google.com", "adsense.google.com", "ads.google.com",
        "analytics.google.com", "tagmanager.google.com",
        "business.facebook.com", "adsmanager.facebook.com",
        "ads.tiktok.com", "app.bingads.microsoft.com", "ads.linkedin.com",
    )

    private val anchoredHost = Regex("^\\|\\|([a-z0-9.\\-]+)\\^")
    private val bareHostRule = Regex("^([a-z0-9.\\-]+)\\$")

    private fun collect(disabledHosts: Set<String>): Triple<List<String>, List<String>, List<String>> {
        val hosts = sortedSetOf<String>()
        val paths = sortedSetOf<String>()
        for (source in FilterListCatalog.bundledSources()) {
            for (raw in source.lines) {
                val line = raw.trim()
                when {
                    line.isEmpty() || line.startsWith("!") || line.startsWith("#") -> Unit
                    line.startsWith("||") ->
                        anchoredHost.find(line.lowercase())?.let { hosts += it.groupValues[1] }
                    line.startsWith("/") && '$' !in line -> {
                        // Bundled path rules carry a trailing '*' so the
                        // filter parser does not read "/ads/" as a regex.
                        val path = line.lowercase().removeSuffix("*").removePrefix("*")
                        if (path.length >= 4) paths += path
                    }
                    else -> bareHostRule.find(line.lowercase())?.let { hosts += it.groupValues[1] }
                }
            }
        }
        val exempt = (exemptHosts + disabledHosts.map { it.lowercase() }).distinct()
        return Triple(hosts.toList(), paths.toList(), exempt)
    }

    /** Builds the document-start script for [disabledHosts] (allowlisted / shield-off sites). */
    fun build(disabledHosts: Set<String>): String {
        val (hosts, paths, exempt) = collect(disabledHosts)
        return script(hosts.take(MAX_HOSTS), paths.take(MAX_PATHS), exempt)
    }

    @Volatile private var cachedDisabled: Set<String>? = null
    @Volatile private var cachedPageWorld: String? = null

    /**
     * The bare page-world guard source (no document-start wrapper), for
     * evaluateJavascript reinstall when a page CSP blocks the
     * DOM-injected copy (see script()). Cached per disabled-host set.
     */
    fun pageWorldScript(disabledHosts: Set<String>): String {
        cachedPageWorld?.takeIf { cachedDisabled == disabledHosts }?.let { return it }
        val (hosts, paths, exempt) = collect(disabledHosts)
        return guardSource(hosts.take(MAX_HOSTS), paths.take(MAX_PATHS), exempt).also {
            cachedDisabled = disabledHosts
            cachedPageWorld = it
        }
    }

    private fun jsonArray(values: List<String>): String =
        values.joinToString(",", "[", "]") { value ->
            buildString {
                append('"')
                for (c in value) {
                    when (c) {
                        '"' -> append("\\\"")
                        '\\' -> append("\\\\")
                        else -> if (c.code < 0x20) append("\\u%04x".format(c.code)) else append(c)
                    }
                }
                append('"')
            }
        }

    private fun jsonString(value: String): String =
        buildString {
            append('"')
            for (c in value) {
                when (c) {
                    '"' -> append("\\\"")
                    '\\' -> append("\\\\")
                    '\n' -> append("\\n")
                    '\r' -> append("\\r")
                    else -> if (c.code < 0x20) append("\\u%04x".format(c.code)) else append(c)
                }
            }
            append('"')
        }

    private fun guardSource(hosts: List<String>, paths: List<String>, exempt: List<String>): String = """
(function(){
  'use strict';
  if (window.__evoShieldGuard) return; window.__evoShieldGuard = true;
  var HOSTS = new Set(${jsonArray(hosts)});
  var PATHS = ${jsonArray(paths)};
  var EXEMPT = ${jsonArray(exempt)};
  function exemptHost(h){
    for (var i = 0; i < EXEMPT.length; i++) {
      var e = EXEMPT[i];
      if (h === e || (h.length > e.length + 1 && h.slice(h.length - e.length - 1) === '.' + e)) return true;
    }
    return false;
  }
  function hostBlocked(h){
    if (HOSTS.has(h)) return true;
    var i = h.indexOf('.');
    while (i !== -1 && i + 1 < h.length) {
      if (HOSTS.has(h.slice(i + 1))) return true;
      i = h.indexOf('.', i + 1);
    }
    return false;
  }
  function blocked(raw){
    if (!raw) return false;
    try {
      var s = (typeof raw === 'string') ? raw : (raw.url || String(raw));
      var u = new URL(s, location.href);
      var p = u.protocol;
      if (p !== 'http:' && p !== 'https:' && p !== 'ws:' && p !== 'wss:') return false;
      var h = u.hostname.toLowerCase();
      if (!h || exemptHost(h)) return false;
      if (hostBlocked(h)) return true;
      var full = u.href.toLowerCase();
      for (var j = 0; j < PATHS.length; j++) { if (full.indexOf(PATHS[j]) !== -1) return true; }
      return false;
    } catch (e) { return false; }
  }
  if (typeof window.fetch === 'function') {
    var origFetch = window.fetch;
    window.fetch = function(input, init) {
      var target = (typeof input === 'string') ? input : (input && input.url);
      if (target && blocked(target)) return Promise.reject(new TypeError('Failed to fetch'));
      // Downloaded lists are far too large to embed above, and the
      // network layer's 403 resolves fetch() instead of rejecting it
      // (measured: resolved:opaque) — so ask native for the full-engine
      // decision on a static-set miss. Fetch/XHR only; subresource
      // loads keep the zero-bridge fast path. Fail open to the network
      // layer on any bridge error.
      if (target && window.__evoShield && typeof window.__evoShield.post === 'function') {
        try {
          var abs = new URL(target, location.href).href;
          if (window.__evoShield.post(abs) === '1') {
            return Promise.reject(new TypeError('Failed to fetch'));
          }
        } catch (e) {}
      }
      return origFetch.apply(this, arguments);
    };
  }
  if (typeof XMLHttpRequest !== 'undefined') {
    var origOpen = XMLHttpRequest.prototype.open;
    var origSend = XMLHttpRequest.prototype.send;
    XMLHttpRequest.prototype.open = function(method, url) {
      this.__evoShieldUrl = url;
      return origOpen.apply(this, arguments);
    };
    XMLHttpRequest.prototype.send = function() {
      if (blocked(this.__evoShieldUrl)) {
        var self = this;
        setTimeout(function() {
          try {
            Object.defineProperty(self, 'readyState', {value: 4, configurable: true});
            Object.defineProperty(self, 'status', {value: 0, configurable: true});
          } catch (e) {}
          try {
            self.dispatchEvent(new ProgressEvent('error'));
            self.dispatchEvent(new ProgressEvent('loadend'));
          } catch (e) {}
        }, 0);
        return;
      }
      return origSend.apply(this, arguments);
    };
  }
  if (typeof navigator !== 'undefined' && navigator && typeof navigator.sendBeacon === 'function') {
    var origBeacon = navigator.sendBeacon.bind(navigator);
    navigator.sendBeacon = function(url, data) {
      return blocked(url) ? false : origBeacon(url, data);
    };
  }
  if (typeof window.WebSocket === 'function') {
    var OrigWebSocket = window.WebSocket;
    window.WebSocket = function(url, protocols) {
      if (blocked(url)) throw new TypeError('Failed to construct WebSocket');
      return protocols !== undefined ? new OrigWebSocket(url, protocols) : new OrigWebSocket(url);
    };
    window.WebSocket.prototype = OrigWebSocket.prototype;
    window.WebSocket.CONNECTING = OrigWebSocket.CONNECTING;
    window.WebSocket.OPEN = OrigWebSocket.OPEN;
    window.WebSocket.CLOSING = OrigWebSocket.CLOSING;
    window.WebSocket.CLOSED = OrigWebSocket.CLOSED;
  }
})();
"""
    private fun script(hosts: List<String>, paths: List<String>, exempt: List<String>): String {
        val guard = guardSource(hosts, paths, exempt)
        // Run in this world when it is the page world; also inject a
        // page-world copy (document-start may be an isolated world, where
        // hooking window.fetch would not affect the page). The guard's
        // own flag makes the second copy a no-op in the main world.
        // NOTE: the DOM-injected copy is subject to page CSP
        // (script-src) and silently never runs under a strict policy;
        // BrowserViewModel reinstalls pageWorldScript() via
        // evaluateJavascript when the __evoShieldGuard flag is absent.
        return """
(function(){
  var GUARD = ${jsonString(guard)};
  try { eval(GUARD); } catch (e) {}
  function inject() {
    try {
      var t = document.documentElement;
      if (!t) return false;
      var s = document.createElement('script');
      s.textContent = GUARD;
      t.appendChild(s);
      s.remove();
      return true;
    } catch (e) { return false; }
  }
  if (!inject()) {
    try {
      var o = new MutationObserver(function() { if (inject()) o.disconnect(); });
      o.observe(document, {childList: true});
    } catch (e) {}
  }
})();
"""
    }
}
