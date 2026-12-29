# EVO Test Evidence — Stability/Performance/Engine update

Rule: evidence first, claims second. Compile-only ⇒ 🟡 unverified.
Nothing is marked ✅ without a named test/run and its actual outcome.

## Baseline (before this update)
- CI run 52530445420 @ `6bbb768`: unit tests+lint+APKs ✅ success;
  API 26 emulator ✅ success; API 36 emulator ❌ failure (known
  `waitForTitle` load-timing flake class; mitigated earlier by load retry,
  still capable of flaking — recorded, not hidden).
- Branch HEAD at brief start: `6bbb768` (contains PR #13 merge line +
  0.6.0-legacy.2 release + regenerated stability baselines 63d14e4).
- Sandbox capability: no JDK/Android SDK ⇒ no local compile/test; all
  compile+test evidence comes from the final CI push (§18) and is recorded
  here with run IDs. CI logs/artifacts that cannot be downloaded from the
  sandbox are reported via check annotations + run URLs, never invented.

## Per-fix evidence
Filled as each fix lands: test names, run IDs, outcomes (pass/fail counts),
and honest gaps (device-only checks → EVO_PENDING.md).

### FIX-12/03/10 (navigation)
- New: `ui/NavigatorTest` — 6 tests (root protection, single pop,
  250 ms duplicate-pop guard, never-empty stack, duplicate-open dedupe,
  home guard). Expected in final CI unit suite; outcome recorded after run.
- Code parity verified by audit: Downloads + History arrows now route
  through the same `closeTopLayer()` as system back; Bookmarks/Settings
  already did. Device gesture hammering: pending (EVO_PENDING.md).
### FIX-09 (tab-group crash)
- `core/tabs TabReducerTest`: +5 tests (move grouped/loose, undo into
  block, same-id create, rapid churn) — contiguity + no loss/duplication.
- `app ui/tabs TabEntriesTest`: 3 tests — single header for contiguous,
  split and multi-group states; unique Lazy keys asserted.
- Outcomes recorded after final CI run.
### FIX-05 (split view)
- `core/tabs SplitStateTest`: +2 tests (visibleTabIds both-panes/maximized,
  SessionVisibility truth table).
- Menu audit: SplitProfileSheet gone; pane menu = Tabs + Split View
  Settings only (grep-verifiable: no profile rows in split UI).
- Dual-pane live behaviour: device pending (EVO_PENDING.md).
### FIX-08 (tracker protection post-migration)
- Existing suites unaffected by construction (synthetic sources):
  `RequestFilterTest`, `FilterEngineTest`, `BlockerDownloadTest`,
  `RealListsTest` (bundledSources() signature unchanged).
- Grep-verified removals: no "EVO Ad Blocker"/"Evo Adblocker" UI strings,
  no ADS catalog entries, baseline-ads.txt deleted, diagnostics gone.
- Deterministic tracker check = CI unit suite + owner device check
  (tracker-heavy site still shows counts). Recorded after final CI.
### FIX-04 (instant navigation)
- `NavigationPolicyTest` +3: acceptance fires once for allowed main-frame
  nav; never for blocked/external/subframe; rewrites go through load only.
- Audit notes: address-bar `load()` already flipped tab URL instantly;
  in-page taps were the gap (now closed via onNavigationAccepted +
  `navigatingTo` progress from tap time). Download links already create
  their record synchronously and fetch-only blank tabs are closed by
  `leaveDownload` (formalized further in FIX-07). No artificial delays
  found in the navigation path; DB/filter work is off-main-thread.
- Device feel (tap→URL/progress immediacy): pending (EVO_PENDING.md).
### FIX-13 (hard reload)
- Engine: `EngineSession.hardReload()` (default = reload; WebView impl
  clears HTTP cache only + reloads; cookies/storage/passwords untouched;
  POST behaviour remains the engine's own reload handling).
- Normal reload now flags loading=true at tap (was silent until response).
- Cosmetics: applied once per document (committed+finished dedupe via
  `PageContext.cosmeticsUrl`, reset on document start).
- UI: long-press Reload (address bar + split band) → sheet with
  Hard Reload / Reload. Device check pending (EVO_PENDING.md).
### FIX-14 (background tabs)
- `SuspensionPolicyTest` +3: downloading tabs survive idle + excess-cap;
  liveSessions flags them. Existing protections confirmed: selected,
  visible split panes, playing media, pinned (idle) already excluded.
- Retention choices now exactly 5/15/30/60/Until memory pressure; default
  15 (was an aggressive 5). "Until memory pressure" also lifts the
  automatic live-session cap; onTrimMemory still releases with state saved.
- Blob-download reads mark their tab (`blobReadTabs`) from prompt to read
  completion; HTTP downloads already outlive tabs by design.
- Unsaved form/scroll state rides the existing saveState-on-release path.
  Device retention behaviour pending (EVO_PENDING.md).
### FIX-01 (PiP)
- No JVM surface to unit-test (framework MediaSession). Evidence =
  source audit (pause-command sources enumerated: PiP toggle, onStop
  suppressed in PiP, MediaCenter transport/noisy only) + suppression
  fix. Device verification explicitly pending (EVO_PENDING.md #1).
### FIX-07 (download engine)
- Unit (CI-pending): SegmentPlanner coverage/collapse/auto, retryDelay
  bounds, downloadRangeWithRetry (503→206 recovery, deadline stop, 404
  no-retry) against the loopback TestServer — added in e07179c.
- Existing downloads tests (resume, Range-ignore restart, redirects,
  cancellation, truncation) remain the regression net.
- Compile/device/throughput evidence pending (EVO_PENDING.md). No
  benchmark numbers claimed anywhere.
### FIX-02 (island visibility)
- Unit (CI-pending): DownloadIslandVisibilityTest (3 cases) — added this commit.
- Device: fade-out/in + no-replay behaviour pending (EVO_PENDING.md).
### FIX-11 (download frames)
- Unit (CI-pending): DownloadFrameTest (3 decision cases) — added this commit.
- Device: row rendering at QUEUED start + private-record check pending.
### FIX-06 (tab groups)
- Unit (CI-pending): TabReducerTest +6, TabEntriesTest +3 — added in d2e1deb.
- Device: collapse tap, header drag (LIST), cross-group drop, close-group
  confirm+undo on hardware pending (EVO_PENDING.md).

## Final CI (§18)
Run ID: TBD · Debug APK link: TBD · SHA-256: TBD · Branch/commit: TBD.
