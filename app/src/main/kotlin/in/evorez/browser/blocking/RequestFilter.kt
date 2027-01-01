package `in`.evorez.browser.blocking

import `in`.evorez.browser.blocker.BlockCategory
import `in`.evorez.browser.blocker.FilterEngine
import `in`.evorez.browser.blocker.RequestTypes
import `in`.evorez.browser.blocker.ResourceTypes
import `in`.evorez.browser.engine.ResourceRequest
import `in`.evorez.browser.engine.isGoogleSignInHost
import `in`.evorez.browser.model.ParsedUrl
import `in`.evorez.browser.model.hostOf
import `in`.evorez.browser.privacy.EffectivePolicy
import `in`.evorez.browser.privacy.PublicSuffixList
import java.util.concurrent.atomic.AtomicInteger
import org.json.JSONArray
import org.json.JSONObject

/** What request filtering needs to know about one tab; written on the main thread, read on network threads. */
class PageContext(@Volatile var policy: EffectivePolicy) {
    @Volatile var committed: String? = null

    /** The main-frame URL currently being fetched; it may still turn out to be a download. */
    @Volatile var pending: String? = null

    /** The document loaded, so titles it sets from now on belong in history. */
    var loaded = false

    /** The load failed; what follows is the engine's error page, not a visit. */
    var failed = false

    /** FIX-13: the URL cosmetics were last applied to in this document. */
    @Volatile var cosmeticsUrl: String? = null

    val ads = AtomicInteger()
    val trackers = AtomicInteger()

    val blocked: Int get() = ads.get() + trackers.get()

    /** What had been blocked when the next document was requested. */
    private var requested: Pair<Int, Int>? = null

    /** The next document was requested: what is blocked from now on belongs to it. */
    @Synchronized
    fun documentRequested() {
        requested = ads.get() to trackers.get()
    }

    /**
     * A document started. Newer WebViews report that only when it commits, by which
     * time it may have had requests blocked, so those are kept.
     */
    @Synchronized
    fun documentStarted() {
        cosmeticsUrl = null
        val before = requested
        requested = null
        if (before == null) {
            ads.set(0)
            trackers.set(0)
        } else {
            ads.addAndGet(-before.first)
            trackers.addAndGet(-before.second)
        }
    }

    /** A document finished loading, so an earlier request was its own, not the next one's. */
    @Synchronized
    fun documentFinished() {
        requested = null
    }

    /** The top-level page a subresource with [referrer] most likely belongs to. */
    fun topFor(referrer: String?): String? {
        val next = pending
        if (referrer != null && next != null && hostOf(referrer) == hostOf(next)) return next
        return committed ?: next
    }
}

/**
 * Why a request was blocked or let through (Shield 2.0 shared decision
 * model). [ShieldDecision.category] stays the counting authority in the
 * ViewModel; the reason is for diagnostics and tests.
 */
enum class ShieldReason {
    USER_DISABLED, ALLOWED_BY_TOGGLE, THIRD_PARTY_FRAME, THIRD_PARTY_SCRIPT,
    BLOCKED_ADS, BLOCKED_TRACKERS, BLOCKED_CUSTOM,
}

data class ShieldDecision(val category: BlockCategory?, val reason: ShieldReason?)

class RequestFilter(
    private val engine: () -> FilterEngine,
    private val suffixes: PublicSuffixList = PublicSuffixList.bundled,
) {
    /** The category to block [request] under, or null to let it through. */
    fun decide(page: PageContext, request: ResourceRequest): BlockCategory? = decideDetailed(page, request).category

    /** Same decision with its [ShieldReason]. */
    fun decideDetailed(page: PageContext, request: ResourceRequest): ShieldDecision {
        if (request.isMainFrame) {
            page.pending = request.url
            page.documentRequested()
            return ShieldDecision(null, null)
        }
        val policy = page.policy
        if (!policy.blockingEnabled) return ShieldDecision(null, ShieldReason.USER_DISABLED)
        val referrer = request.headers.entries.firstOrNull { it.key.equals("Referer", true) }?.value
        // Shield 2.0: an unknown page context must not skip the engine
        // (the previous allow-by-default leaked early/restored-tab
        // requests). Fall back to the referer, then to the request URL
        // itself (first-party assumption): domain-scoped rules may miss,
        // unscoped host/path rules still match.
        val top = page.topFor(referrer) ?: referrer ?: request.url
        val types = RequestTypes.infer(request.url, request.headers, false)
        val host = hostOf(request.url) ?: return ShieldDecision(null, null)
        val topHost = hostOf(top)
        // Sign-in endpoints are exempt from the blunt third-party toggles: blocking
        // accounts.google.com's script or frame is how strict mode breaks Google login.
        if (topHost != null && suffixes.isThirdParty(host, topHost) && !isGoogleSignInHost(host)) {
            if (policy.toggles.blockThirdPartyFrames && types == ResourceTypes.SUBDOCUMENT) {
                return ShieldDecision(BlockCategory.ADS, ShieldReason.THIRD_PARTY_FRAME)
            }
            if (policy.toggles.blockThirdPartyScripts && looksLikeScript(request, types)) {
                return ShieldDecision(BlockCategory.ADS, ShieldReason.THIRD_PARTY_SCRIPT)
            }
        }
        val match = engine().match(request.url, referrer ?: top, types) ?: return ShieldDecision(null, null)
        return when (match.category) {
            BlockCategory.ADS -> ShieldDecision(
                match.category.takeIf { policy.toggles.blockAds },
                if (policy.toggles.blockAds) ShieldReason.BLOCKED_ADS else ShieldReason.ALLOWED_BY_TOGGLE,
            )
            BlockCategory.TRACKERS -> ShieldDecision(
                match.category.takeIf { policy.toggles.blockTrackers },
                if (policy.toggles.blockTrackers) ShieldReason.BLOCKED_TRACKERS else ShieldReason.ALLOWED_BY_TOGGLE,
            )
            BlockCategory.CUSTOM -> ShieldDecision(match.category, ShieldReason.BLOCKED_CUSTOM)
        }
    }

    // Classic <script> requests carry no Origin header, unlike cross-origin fetch and XHR.
    private fun looksLikeScript(request: ResourceRequest, types: Int): Boolean {
        if (types == ResourceTypes.SCRIPT) return true
        if (types and ResourceTypes.SCRIPT == 0 || request.method != "GET") return false
        val path = ParsedUrl.parse(request.url)?.rest.orEmpty().substringBefore('?').substringBefore('#')
        return '.' !in path.substringAfterLast('/') && request.headers.keys.none { it.equals("Origin", true) }
    }
}

/**
 * Element hiding. The generic stylesheet is installed as a document-start script;
 * per-site selectors and exceptions are applied when each page commits.
 */
class Cosmetics {
    private var cachedEngine: FilterEngine? = null
    private var cachedDisabled: Set<String> = emptySet()
    private var cachedScript: String? = null

    /** Script for every new document, or null when there is nothing to hide globally. */
    fun documentStartScript(engine: FilterEngine, disabledHosts: Set<String>): String? {
        if (engine === cachedEngine && disabledHosts == cachedDisabled) return cachedScript
        cachedEngine = engine
        cachedDisabled = disabledHosts
        cachedScript = if (engine.cosmetics.genericCount == 0) null else {
            val skip = JSONArray((engine.cosmetics.exceptionDomains + disabledHosts).toList())
            """
            (function(){
              var skip = new Set($skip);
              for (var h = location.hostname; h; h = h.indexOf('.') < 0 ? '' : h.slice(h.indexOf('.') + 1)) if (skip.has(h)) return;
              var s = document.createElement('style');
              s.id = '$GENERIC_ID';
              s.textContent = ${JSONObject.quote(engine.cosmetics.genericStylesheet)};
              function attach() {
                var root = document.head || document.documentElement;
                if (!root) return false;
                if (!document.getElementById(s.id)) root.appendChild(s);
                return true;
              }
              if (!attach()) {
                var observer = new MutationObserver(function() { if (attach()) observer.disconnect(); });
                observer.observe(document, {childList:true});
              }
            })();
            """.trimIndent()
        }
        return cachedScript
    }

    /** Script that brings an already loaded [url] to the right element-hiding state. */
    fun pageScript(engine: FilterEngine, url: String, enabled: Boolean, hasDocumentStart: Boolean, videoAds: Boolean = false): String {
        val cosmetics = if (enabled) engine.cosmeticsFor(url) else null
        val host = hostOf(url).orEmpty()
        val youtube = host == "www.youtube.com" || host == "youtube.com" || host == "m.youtube.com"
        val video = if (youtube) {
            val active = videoAds && cosmetics != null && !cosmetics.disabled &&
                engine.statsBySource.containsKey("evo-baseline-ads")
            "$VIDEO_FILTER($active);"
        } else ""
        val generic: String? = when {
            cosmetics == null || cosmetics.disabled || cosmetics.genericDisabled -> ""
            cosmetics.genericExceptions.isNotEmpty() -> {
                val excluded = cosmetics.genericExceptions.mapTo(HashSet()) { "$it{display:none!important}" }
                engine.cosmetics.genericStylesheet.lineSequence().filterNot { it in excluded }.joinToString("\n")
            }
            // Hosts skipped by the document-start script, or WebViews without it, need the sheet here.
            !hasDocumentStart || isSkipped(engine, host) -> engine.cosmetics.genericStylesheet
            else -> null
        }
        val specific = if (cosmetics == null || cosmetics.disabled) "" else {
            cosmetics.selectors.joinToString("") { "$it{display:none!important}\n" }
        }
        return """
            $video
            (function(generic, specific){
              function set(id, css) {
                var s = document.getElementById(id);
                if (css === null) return;
                if (!css) { if (s) s.remove(); return; }
                if (!s) { s = document.createElement('style'); s.id = id; (document.head || document.documentElement).appendChild(s); }
                if (s.textContent !== css) s.textContent = css;
              }
              set('$GENERIC_ID', generic);
              set('$SITE_ID', specific);
            })(${generic?.let(JSONObject::quote) ?: "null"}, ${JSONObject.quote(specific)});
        """.trimIndent()
    }

    private fun isSkipped(engine: FilterEngine, host: String): Boolean {
        var suffix = host
        while (suffix.isNotEmpty()) {
            if (suffix in engine.cosmetics.exceptionDomains) return true
            val dot = suffix.indexOf('.')
            if (dot < 0) break
            suffix = suffix.substring(dot + 1)
        }
        return false
    }

    private companion object {
        // Keep playback, transport controls and the media timeline entirely site-owned.
        const val VIDEO_FILTER = """
(function(enabled) {
  'use strict';
  if (window !== window.top || location.protocol !== 'https:' ||
      !/^(www\.|m\.)?youtube\.com$/.test(location.hostname)) return;
  var key = '__evoShieldVideoCleanup';
  if (typeof window[key] === 'function') window[key]();
  if (!enabled || !document.documentElement) return;
  var frame = 0, last = null, player = null;
  var ads = 'ytd-ad-slot-renderer,ytm-ad-slot-renderer,ytd-promoted-video-renderer,' +
    'ytm-promoted-video-renderer,ytd-display-ad-renderer,ytm-display-ad-renderer,' +
    'ytd-in-feed-ad-layout-renderer,ytm-in-feed-ad-layout-renderer,' +
    'ytd-promoted-sparkles-web-renderer,ytm-promoted-sparkles-web-renderer,' +
    '#masthead-ad,#player-ads';
  var sheet = document.createElement('style');
  sheet.textContent = ads + '{display:none!important}';
  (document.head || document.documentElement).appendChild(sheet);
  function check() {
    frame = 0;
    if (!player || !player.isConnected) bind();
    if (!player || !player.classList.contains('ad-showing')) { last = null; return; }
    var button = player.querySelector('button.ytp-skip-ad-button,button.ytp-ad-skip-button,button.ytp-ad-skip-button-modern');
    if (!button || button.disabled || button.getAttribute('aria-disabled') === 'true' ||
        !button.getClientRects().length || button.closest('[hidden],[aria-hidden="true"]') || getComputedStyle(button).visibility !== 'visible') {
      last = null;
      return;
    }
    if (last === button) return;
    last = button;
    button.click();
  }
  function queue() { if (!frame) frame = requestAnimationFrame(check); }
  var inside = new MutationObserver(queue);
  var outside = new MutationObserver(function() {
    if ((player && !player.isConnected) || (!player && document.getElementById('movie_player'))) queue();
  });
  function bind() {
    inside.disconnect();
    player = document.getElementById('movie_player');
    if (player) inside.observe(player, {subtree:true, childList:true, attributes:true,
      attributeFilter:['class','disabled','aria-disabled','hidden']});
  }
  function navigate() { bind(); queue(); }
  window[key] = function() {
    inside.disconnect();
    outside.disconnect();
    if (frame) cancelAnimationFrame(frame);
    document.removeEventListener('yt-navigate-finish', navigate);
    sheet.remove();
    delete window[key];
  };
  outside.observe(document.documentElement, {childList:true, subtree:true});
  document.addEventListener('yt-navigate-finish', navigate);
  navigate();
})
"""
        const val GENERIC_ID = "evo-cosmetic"
        const val SITE_ID = "evo-cosmetic-site"
    }
}
