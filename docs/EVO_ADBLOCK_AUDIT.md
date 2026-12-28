# EVO-03 Adblock Audit

Date: 2026-12-28. Owner screenshot (`Screenshot_20261228-181648_Evo.png`):
"Evo Ad Blocker · 318 rules", "EasyList · 85,887 rules", "EasyPrivacy ·
57,174 rules", AdGuard lists showing raw socket errors with local IP:port,
dead/retrying states. Rule count ≠ effectiveness (owner rule).

## Current architecture (confirmed by audit)

- Engine: `core/blocker` — ABP-style parser (`FilterParser.kt`), indexed
  matcher (`FilterIndex.kt`, host/token buckets + regex), cosmetic index
  (`CosmeticIndex.kt`), `FilterEngine` (immutable, built off main thread,
  swapped atomically via StateFlow). Supports: `||host^`, path patterns,
  `$important`, `@@` exceptions, `domain=` / `~domain` / entity `.*`,
  `third-party`/`~third-party`, `denyallow`, regex `/…/`, types
  (script/image/css/xhr/media/font/object/ping/websocket/other/popup/
  document/subdocument), `$elemhide`/`$generichide` page flags, cosmetic
  `##`/`#@#`/`#?$#` (check parser coverage at impl time).
- Precedence: block match → allow match (unless `$important`) → page-level
  `@@…$document` allow-all. Dedup: FilterIndex buckets keyed by pattern;
  duplicate rules across lists collapse in index (size = unique enforced).
- Catalog (`FilterListCatalog.kt`): baseline (bundled resources
  `/evo/baseline-ads.txt`, `/evo/baseline-trackers.txt`), EasyList +
  EasyPrivacy (easylist.to + adblockplus.org fallback), AdGuard Base/
  Tracking/Mobile (filters.adtidy.org/extension/ublock/filters/{2,3,11}.txt,
  NO fallback), regional lists (adblockplus.org), custom user lists.
- Manager (`BlockerManager.kt`): downloads to `files/filters/<id>.txt.tmp`
  → rename (atomic-ish); ETag/Last-Modified conditional requests; manual
  HTTPS-only redirect following (≤5 hops); 20 s connect / 60 s read timeouts;
  40 MB cap; HTML-response detection; status persisted `status.json`;
  compile on Dispatchers.Default; update on start when stale (>4 days) or
  errored/missing.
- UI (`PrivacySettings.kt BlockingSettings`): baseline row with rule count,
  auto-update switch, update-now, per-list rows (name + subtitle: raw error
  OR "N rules" OR description/URL + switch), custom lists, user rules editor
  (20k char cap, unsupported lines stripped on save), allowed sites list.

## Defects confirmed

1. **Raw network errors in UI.** `download()` catches `IOException` →
   `Failed(e.message)` where message is e.g.
   "failed to connect to /192.168.x.x (port 443) …" — private IP + port +
   stack-adjacent text shown verbatim (screenshot). Must sanitize to
   user-safe categories.
2. **No empty/partial-update protection.** Any HTTP 200 non-HTML body
   replaces the known-good file, even a truncated 200-line stub of an
   85k-line list. Parse stats then show tiny counts; protection silently
   collapses. Need line-count sanity vs previous file + absolute minimum.
3. **No exponential backoff.** Fixed 1.5 s delay between 3 attempts
   (primary → mirror → primary). Spec requires backoff + offline tolerance.
4. **AdGuard lists have no fallback mirror** (only `fallbackUrl` on
   EasyList/EasyPrivacy). One dead CDN endpoint = permanent error row.
5. **Stats dishonesty.** Per-list "rules" = parsed network+cosmetic incl.
   duplicates and incl. allow/page rules; unsupported counted separately
   but not shown distinctly; no single "active enforced unique" number;
   blocked-request counts exist elsewhere (privacy stats) but UI conflates.
6. **Baseline displayed as one row** while status map keys are
   `evo-baseline-ads`/`-trackers` — counts derived ad hoc in UI.
7. **"318 rules" headline with everything else errored** reads as
   protection when only baseline enforced — UI must say so plainly.

## Engine choice: repair Kotlin vs integrate maintained engine

Options considered (owner §EVO-03):
- **brave/adblock-rust** (Rust, MPL-2.0): mature, used by Brave. Needs
  Rust+NDK cross-compile in CI (arm64 .so), JNI layer, ~several MB native,
  build-time + maintenance risk in this repo's CI (no NDK/Rust today).
- **uBlock Origin / uAssets**: GPL-3.0; JS engine inside WebView not viable
  for request interception (needs blocking infrastructure WebView lacks);
  porting uBOL (Rust/WASM) same NDK problem.
- **AdGuardHome/adblock (Go)**: server-oriented; same native-binary problem.
- **Repair existing Kotlin engine**: already ABP-correct on tested surface
  (17 unit tests in core/blocker), zero new deps, APK size unchanged,
  Android/ARM64 native, startup = background compile (already off main).

**Decision: repair + harden the Kotlin engine.** Rationale: correctness of
the update pipeline and honest accounting are the observed failures, not
matcher semantics; native integration risk (CI toolchain, JNI crashes,
licence review) outweighs marginal matcher gains. Revisit adblock-rust only
if a measured coverage gap appears (see interception audit below).
Licences: EasyList (GPL-3.0 WITH Classpath-exception style grant for
embedding in browsers — lists are downloaded at runtime, not bundled;
bundled baseline is original EVO rules). AdGuard lists: free for personal
use via official endpoints. No list content is redistributed in the APK
except EVO's own baseline.

## Fix plan (implemented in P1, this file updated with results)

1. Sanitize errors: map exception types to fixed user strings; never render
   `e.message`. Strings: timeout / couldn't reach server / connection
   failed / secure connection failed / server error (HTTP nnn) / invalid
   list content / list too large / storage failed. Log details only to
   status file? No — nowhere user-visible; keep `Log.w` tag-only if needed.
2. Update integrity: before rename, require ≥10 non-comment lines AND
   ≥50% of previous file's line count (when previous exists and is >100
   lines). Reject → keep old file, status error "The updated list looked
   incomplete, so the previous version was kept".
3. Backoff: attempts [primary, fallback?, primary] with delays 2 s → 8 s
   (cap), jitter-free deterministic; respect existing updateLock.
4. AdGuard fallbacks: add official mirror URLs on filters.adtidy.org
   windows path only where the endpoint pattern is the documented sibling
   (`/windows/filters/2.txt` etc. — verify pattern parity; if unverifiable
   offline, keep single URL + stronger retry and say so in UI "last try"
   info). Regional adblockplus.org lists already official.
5. Honest accounting (UI + engine):
   - `FilterEngine.activeRuleCount`: unique enforced = blocks.size +
     allows.size + pageAllows.size + cosmetic unique count. Expose
     `cosmetics.size` from CosmeticIndex.
   - Per-source detail (secondary screen/expandable): downloaded lines,
     parsed network, parsed cosmetic, unsupported skipped, duplicates
     (parsed − unique contribution), last successful update, sanitized
     error + per-list Retry.
   - Header card: "Evo Adblocker" + active unique count + last successful
     update (max updatedAt of enforced sources) + auto-update switch +
     protection summary (from existing toggles) + allowed-sites count with
     Manage anchor.
6. Interception coverage audit: read `WebViewSession` shouldInterceptRequest
   mapping — verify each ResourceType (document/main-frame passthrough,
   subframe, image, script, stylesheet, media, xhr/fetch, font, ping,
   websocket n/a in WebView, popup via onCreateWindow matchPopup), private/
   profile/split sessions all route through same engine StateFlow. Document
   limits (no WebSocket interception in Android WebView; service-worker
   requests not interceptable; cosmetic needs JS enabled pages).
7. Before/after measurement table (fill at impl):
   | Metric | Before | After |
   |---|---|---|
   | Baseline parsed (ads+trackers) | 318 (screenshot) | TBD from stats |
   | Active unique enforced | not shown | TBD |
   | Unsupported skipped (EasyList) | counted, hidden | TBD |
   | Error text | raw socket/IP | sanitized |

## Coverage limits to document in Settings UI (info dialog)
- Blocking happens in WebView request interception: service workers,
  WebSocket handshakes and some media streaming (MSE/DASH segments fetched
  via XHR are covered when typed as media/xhr) may bypass types.
- Cosmetic hiding needs page load with JS bridge; reader/private same engine.
- Rule count is not a protection score.

## Implementation results (2026-12-28)

Decision executed: **repair/harden the Kotlin engine** (rationale above).
Native adblock-rust integration rejected: no NDK/Rust toolchain in CI,
JNI risk, vs a tested Kotlin matcher whose real failures were pipeline/UI.

Changes:
- Errors sanitized at source (`BlockerManager.userErrorFor`): fixed friendly
  strings per exception type; raw IP/port/stack text can no longer reach
  Settings. HTTP failures show only the status code. Unit-tested
  (`BlockerDownloadTest`, incl. IP-leak fixtures from the owner screenshot).
- Integrity guard (`acceptDownload`): a download must have ≥10 lines and
  ≥50% of the previous file's line count before it may replace the
  known-good list; rejected updates keep the old file + plain reason.
- Backoff: publisher → (2 s) official mirror → (8 s) publisher.
- AdGuard lists gained official fallbacks on filters.adtidy.org/windows/
  filters/{2,3,11}.txt (2.txt verified live 2026-12-28: AdGuard Base
  v2.5.14.75; 3/11 same official pattern).
- Build-time dedup in `FilterEngine.build` (signature over pattern/anchors/
  types/party/domains/flags): identical rules across lists enforced once.
  Per-source *parsed* stats unchanged (honest download accounting).
  `FilterEngine.activeRuleCount` = unique blocks+allows+page-allows+
  cosmetic rules; `CosmeticIndex.size` added.
- UI unified card: "Evo Adblocker" + active unique count, protection level
  (opens Privacy), last successful update, auto-update, update now,
  built-in rules toggle, "How blocking works" info dialog (limits).
  Per-list rows: value = parsed rules / "Needs attention" / "Downloading…";
  tap expands detail: status (sanitized error in danger color), downloaded
  lines, parsed rules, skipped unsupported, last updated, per-list Retry.
  Allowed sites collapsed behind a count row until expanded.

## Interception coverage audit (code-confirmed)

Path: `WebViewSession.shouldInterceptRequest` → `BrowserViewModel.intercept`
→ `RequestFilter.decide` (per-tab `PageContext.policy`, profile/split/
private all share engine StateFlow).
- Subresources (subframe, image, script, stylesheet, media, font, XHR/fetch,
  ping, other): matched with types inferred by `RequestTypes.infer`
  (extension → Accept header → Range/media heuristic; unknown extensionless
  requests treated as XHR/OTHER/SCRIPT candidates). Same engine for
  private tabs, named profiles and both split panes ✓.
- Main-frame documents: never blocked (`decide` returns Allow for main
  frame) — `$document` block rules are not enforced on the top page.
  Page-level `@@$document` exceptions DO disable blocking per page ✓.
- Redirects: navigation policy + interception see redirect requests;
  main-frame redirects re-enter decide as main frame (allowed, then page
  policy re-resolves).
- Popups: `onCreateWindow` + `matchPopup` (POPUP type) via navigation
  policy; popup start navigation blocked when matched.
- Service workers: `interceptServiceWorker` re-checks SW fetches against
  the engine with document type forced to subresource (Referer-derived
  page). Coverage where the SW reports a Referer.
- Cosmetic: document-start generic stylesheet + per-page specific selectors
  and exceptions (`Cosmetics`), generic-hide per domain, JS-disabled pages
  get no cosmetic injections.
- Known limits (documented in the in-app info dialog): WebSocket
  handshakes cannot be intercepted in Android WebView; requests WebView
  does not surface (some MSE/DASH segment fetches typed ambiguously,
  extensionless non-XHR loads) rely on heuristic typing; rule count ≠
  protection score.

## Before / after (owner screenshot baseline)

| Metric | Before | After |
|---|---|---|
| Headline on Ad Block page | "318 rules" (baseline only) amid raw errors | "${active unique} active rules" card value |
| EasyList in UI | "85,887 rules" (parsed, dup-inflated) | Detail: downloaded lines + parsed + skipped; header counts unique only |
| AdGuard failure text | raw socket/IP:port exception | "Couldn't connect to the list server" etc. + Retry |
| Truncated update | silently replaced good list | rejected, previous kept, plain reason |
| Retry timing | fixed 1.5 s | 2 s → mirror → 8 s backoff |
