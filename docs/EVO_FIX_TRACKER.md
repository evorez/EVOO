# EVO Fix Tracker — FIX-01 … FIX-14

Statuses: ⬜ Pending · 🔵 Working · 🟡 Implemented but unverified ·
✅ Verified with evidence · 🔧 Incomplete · 🔒 Genuine external blocker.

Each entry is completed as its fix lands: requirement, root cause, relevant
files, selected approach, implementation, acceptance criteria, tests, actual
results, remaining limitations, commit hash, next action.

---

## FIX-01 — YouTube PiP (P1)
- Status: 🟡 Implemented but unverified (device pending — see below)
- Observation: mobile-UA YouTube repeatedly pauses in PiP; desktop UA on
  the same device/WebView does not. Entry/exit pauses were already fixed
  (@776f4ab); this is the *repeated during-PiP* remainder.
- Audit (ruled out): activity lifecycle re-pauses (onStop suppresses the
  pause command in PiP; sessions stay resumed via visibility policy),
  surface reparenting (PiP keeps the page + fullscreen view composed
  underneath; WebContent reparents safely), overlay chrome (suppressed),
  aspect ratio (clamped-params logic sound), PiP toggle action (user-only).
- Root-cause hypothesis (best evidence): competing media sessions. EVO
  publishes its own framework MediaSession and marks it active whenever
  anything plays (`media/MediaCenter.kt`). Mobile YouTube drives its
  player from its JS MediaSession and pauses on losing session focus;
  the desktop player ignores that signal — matching the owner's clue
  exactly. Secondary suspect (unfixable app-side, documented): Chromium
  page-visibility reporting inside PiP windows on some WebView versions.
- Fix: `MediaCenter.suppressPublish` — while in PiP, EVO's session is
  never published/active and the audio-noisy receiver stands down; state
  tracking continues. Toggled from
  `MainActivity.onPictureInPictureModeChanged`. The page's own session
  owns transport in PiP; EVO's resumes on PiP exit. No forced play(), no
  UA change, no fake loops; intentional pauses (PiP button, transport,
  noisy-audio outside PiP) still work.
- Acceptance: with mobile UA, YouTube PiP plays without repeated pauses;
  PiP play/pause button still controls the video; ordinary HTML5 <video>
  behaves the same; lock-screen controls come from the page session in
  PiP and from EVO again after exit.
- Tests: no JVM-testable surface (framework MediaSession); evidence is
  the audit above + owner device run (EVO_PENDING.md: mobile vs desktop
  UA, 3-minute PiP watch, HTML5 video page, PiP toggle button).
- Limitations: if a given WebView build reports the page hidden in PiP,
  mobile players that obey visibility may still pause — that is an
  engine/platform behaviour no compliant app-side code can override.
- Commit: this commit · Next: P2 (FIX-07 → FIX-02 → FIX-11).

## FIX-02 — Download Dynamic Island visibility (P2)
- Status: 🟡 Implemented but unverified (device pending)
- Root cause: island stayed composed+visible over the Downloads screen
  (duplicate info), and hiding via `shown = null` removed it instantly
  then replayed the full enter animation on return (flicker).
- Fix: `hiddenByScreen = (nav.current == Screen.Downloads)` from EvoRoot;
  island fades in place (alpha animation, state/animators preserved,
  pointer + semantics disabled while hidden) and fades back on leave.
  User-dismissed state is untouched, so a dismissed island stays dismissed;
  an active candidate reappears. Downloads themselves are controller-side
  and unaffected. Pure decision `downloadIslandVisible(active, hidden)`
  extracted and unit-tested (DownloadIslandVisibilityTest).
- Acceptance: covered on device (enter/leave Downloads mid-download, no
  flicker, progress continues) — pending.
- Commit: this commit · Next: FIX-11.

## FIX-03 — Downloads back-navigation crash (P0)
- Status: ⬜ Pending
- Requirement: Downloads → system gesture / button / toolbar arrow / rapid
  repeated back never crashes; downloads continue after leaving.
- Root cause / files / approach: TBD (shares FIX-12 audit).
- Acceptance: single-pop guarantee; regression test(s) named in EVO_CRASH_REPORT.
- Tests: TBD. Results: TBD. Limitations: gesture timing needs device.
- Commit: — · Next: FIX-12 audit.

## FIX-04 — Instant link & new-tab response (P1)
- Status: 🟡 Implemented but unverified (device feel pending)
- Requirement: navigation accepted → destination state + URL reflected
  immediately, homepage dismissed, lightweight loading surface, no fake
  progress, no unrelated previous page shown; download links show a
  "preparing" state without blank tabs.
- Root cause / files / approach: TBD (creation/session/filter init audit).
- Acceptance: tests around navigation-accept state transitions.
- Tests: TBD. Results: TBD. Limitations: TBD.
- Commit: — · Next: audit in P1.

## FIX-05 — Split View stability & simultaneous tabs (P0)
- Status: 🟡 Implemented but unverified (device pending)
- Requirement (owner decision): Split View menu contains ONLY Tabs +
  Split View Settings (no profile controls). Both panes operational
  simultaneously; touching one never suspends the other.
- Root cause: `BrowserViewModel.activate()` paused the previously
  selected session (`previous.setActive(playing)`) on every focus switch
  — in split view that froze the *visible* other pane (timers/media/
  rendering stall). `onStart()` also resumed only the selected session,
  leaving the secondary pane paused after backgrounding. Pane profile
  switching (`setSplitProfile`) was the historical crash path (58501c8
  had already disabled its UI).
- Approach/files: pure visibility policy in `core/tabs SplitState.kt`
  (`SplitState.visibleTabIds`, `SessionVisibility.shouldRun`);
  `BrowserViewModel.applySessionVisibility()` as the single rule
  (visible ⇒ resumed; playing media keeps running), applied from
  `activate()`, `ensureSecondarySession()`, `setPaneMaximized()`,
  `onStart()`. `setSplitProfile*` removed entirely.
  UI (`BrowserScreen.kt`): `SplitProfileSheet` deleted; pane chip opens
  `SplitPaneMenu` with exactly Tabs + Split View Settings (layout, swap,
  maximize/restore, exit). Normal-mode profiles untouched.
- Acceptance: split menu has no profile rows; both pane sessions run
  while shown (policy tests); suspension/trim already protect pane tabs.
- Tests: `SplitStateTest` +2 (visibility sets, shouldRun truth table).
  Device: two live pages, alternate touches/scrolls, video + scroll in
  other pane (EVO_PENDING.md). Audio: two playing panes mix per platform
  audio focus — respected, not overridden.
- Remaining limitations: IME/keyboard focus follows the active pane;
  orientation change recreates pane layouts (sessions reparent safely).
- Commit: this commit · Next: P1 (FIX-08).

## FIX-06 — Complete tab group system (P3)
- Status: 🟡 Implemented but unverified (CI + device pending)
- Audit: model/reducer/UI already had create (tab long-press menu), add-to,
  remove-from, rename, recolor, ungroup, single close+undo, tab drag reorder
  with chip-drop and edge auto-scroll. Missing: collapse/expand, group
  reorder, cross-group drag (move() snapped tabs back into their block),
  drag-out ungroup, group close with confirm+undo (undo stripped groupId
  because pruneGroups deleted definitions), drop highlight for groups.
- Implemented:
  - `TabGroup.collapsed` (persisted via session; private groups stay
    memory-only as before). entries() emits header-only for collapsed
    groups; search overrides collapse so matches still show. Header tap /
    chevron toggles; semantics announce state.
  - `TabReducer.place(id, beforeId, groupId)`: atomic drag commit —
    position + group assignment (join group below drop / above at end;
    drop-back-between-same-neighbours is a no-op keeping the group).
    Guards: pinned never grouped, same mode, same profile as members.
  - `TabReducer.moveGroup(groupId, toBlockIndex)`: whole-block reorder
    within visible (mode+profile) sequence, pinned zone never crossed,
    other profiles/modes untouched. UI: LIST header long-press drag
    (animateItem settle) + GroupDialog Move earlier/later (covers GRID).
  - `TabReducer.closeGroup`: one undoable closeMany batch. closeMany now
    records pruned group definitions in `TabsState.closedGroups`;
    undo() restores them so tabs return INTO their group (name/color/
    collapsed intact). SessionCodec/ProfileTabs keep closedGroups paired
    with undoStack (cleared on persist/profile removal).
  - GroupDialog: Collapse/Expand, Move earlier/later, Close group with
    two-step confirm (DANGER), then VM closeGroup offers Undo.
  - Drag polish: tab-drag highlights hovered group header (+haptic);
    edge auto-scroll reused by header drag; drop-below-last appends.
- Tests: TabReducerTest +6 (collapse, moveGroup, pinned clamp, place
  cross-group, wrong-mode refusal, closeGroup-undo restore);
  TabEntriesTest +3 (collapsed header-only, search override, block helpers).
- Single source of truth: all mutations via TabReducer on TabsState.
  Persistence via existing SessionCodec (normal groups incl. collapsed).
- Limitations: header drag is LIST-only (GRID uses dialog moves);
  drag-out ungroup needs drop between ungrouped neighbours (menu path
  remains explicit).
- Commit: d2e1deb (+ this docs fix) · Next: P4 integration.

## FIX-07 — Advanced high-speed download engine (P2)
- Status: 🟡 Implemented but unverified (CI + device pending)
- Audit: engine already had probed segmented mode (4 fixed parts, 206
  validation, part-merge, validator-based resume) gated by the 2X toggle;
  gaps were fixed connection count, no retry, no queue/constraints.
- Implemented:
  - `SegmentPlanner` (core/downloads): Auto/1/4/8/16/32 (32 ceiling),
    Auto = 4 Wi-Fi / 2 metered; ≥≈1 MiB segments; <4 MiB or 1-connection
    collapses to stream. Non-overlapping exact coverage (unit-tested).
  - Probe requires 206 + parseable Content-Range; Range-ignoring servers
    always take the single-stream path (no corruption possible). Parts
    merge only after every segment completes in-range.
  - `downloadRangeWithRetry`: 3 attempts, exp backoff+jitter (≤8s+250ms),
    10-min segment deadline; 408/429/5xx/I/O/EOF retryable, other 4xx and
    wrong-position fail fast. Pause/cancel always wins.
  - Queue: max-simultaneous (default 3, up to Unlimited) with QUEUED
    persistence + 20s promotion ticker + promote-on-finish; manual resume
    jumps to front (priority). pauseAll kept.
  - Constraints: Wi-Fi-only, battery floor (15/25/50%), StatFs storage
    precheck when size known, per-transfer speed cap (KB/s throttle stream).
  - Honest UI: measured speed, bytes/total (indeterminate when unknown),
    ETA from measured speed, live connection count when >1.
  - Resume persistence: record (id/url/dest/size/validator/received) as
    before + parts kept in-session on pause; validator change → clean
    restart. Limitation: part URIs are memory-only (process-death resume
    re-fetches parts; output stays correct) — see EVO_DOWNLOAD_ENGINE.md.
- Tests: additions in DownloadsTest (planner coverage/collapse/auto,
  backoff bounds, retry 503→206 recovery, deadline stop, 404 no-retry).
  Benchmarks: none claimed; device measurement pending (EVO_PENDING.md).
- Commit: e07179c (+ this docs fix) · Next: FIX-02 → FIX-11 → FIX-06.

## FIX-08 — Remove adblocking, preserve tracker protection (P1)
- Status: 🟡 Implemented but unverified (CI + device pending)
- Checkpoint before removal: commit `6ba9768` (FIX-05) — fully recoverable.
- Requirement (supersedes all prior adblock work): remove the ad system;
  tracker protection must keep working.
- Audit: one shared engine (`core/blocker`) fed by categorized sources.
  Advertising entered only through sources: baseline-ads half, EasyList,
  AdGuard Base/Mobile, regional lists. Tracker protection = EasyPrivacy +
  AdGuard Tracking + baseline-trackers, counted separately end-to-end.
- Removed:
  - Catalog advertising lists (above) from `FilterListCatalog`; only
    `easyprivacy` + `adguard-tracking` (both TRACKERS) download now.
  - `baseline-ads.txt` resource + baseline ads source; baseline is now
    "EVO Tracker Protection" (trackers half only).
  - "EVO Ad Blocker" settings page → "Tracker Protection" (rule count,
    protection level, last update, auto-update, update now, allowed
    sites — all tracker-scoped now).
  - "Block ads" switches (protection page + Privacy Dashboard), "Ad
    blocking" status row, "ads blocked" total, ads half of the 7-day chart.
  - "Your rules" editor, custom-list loading and user-rules compilation
    (`BlockerManager` compiles catalog trackers only; stored settings
    fields remain inert for compatibility).
  - Gate-1 request-diagnostics logger (`RequestDiagnostics.kt` + VM
    hooks + settings UI) — it existed to diagnose ad blocking.
  - Settings search entries for ads/adblocker.
- Preserved (verified by audit + existing tests): tracker rules and
  updates, Privacy Dashboard (trackers/HTTPS), per-site blocking toggle,
  pop-up blocking (now matches tracker rules only), cosmetic infrastructure
  fed by tracker lists, Private DNS, HTTPS upgrading, cookies, private
  browsing, shared engine/parser/index.
- Migration: installs with `easylist` in `enabledFilterLists` simply
  resolve to nothing (catalog intersection); baseline keeps working via
  its trackers half. New installs default to {evo-baseline, easyprivacy}.
- Honest remnant: `BlockCategory.ADS` still exists inside the engine
  (third-party blunt toggles return it; stats table keeps its historical
  column, no longer fed by network rules or shown anywhere). No ADS
  *source* exists, so in practice only trackers are ever blocked/counted.
- Acceptance: tracker tests green (RequestFilter/FilterEngine suites use
  synthetic sources, unaffected); final CI + device tracker check pending.
- Commit: this commit · Next: FIX-04.

## FIX-09 — Tab-group crash (P0)
- Status: ⬜ Pending
- Requirement: adding a tab to a group must not crash; no lost/duplicate tabs,
  no corrupted group state across restart/rapid ops/load-in-progress.
- Root cause / files / approach: TBD (see EVO_CRASH_REPORT.md).
- Acceptance: reducer/invariant tests for the reported scenarios.
- Tests: TBD. Results: TBD. Limitations: TBD.
- Commit: — · Next: audit in P0 (after FIX-12).

## FIX-10 — Settings back crash (P0)
- Status: 🟡 Implemented but unverified (device pending)
- Requirement: every nested Settings screen survives system gesture,
  predictive back (incl. cancellation), toolbar arrow, 3-button nav, rapid
  nav, back-during-animation/keyboard/preference-update; one action = one
  valid transition.
- Root cause / files / approach: TBD (shares FIX-12 audit).
- Acceptance: single-pop guarantee in shared scaffold; regression coverage.
- Tests: TBD. Results: TBD. Limitations: gesture feel needs device.
- Commit: — · Next: FIX-12 audit.

## FIX-11 — Download file frame & source logo (P2)
- Status: 🟡 Implemented but unverified (device pending)
- Audit: rows had a plain file-type IconTile from creation (good), but no
  source mark; `FaviconIcon` fetches over the network (Google service +
  site /favicon.ico) — unusable here per FIX-11 (cached only, no
  third-party, no pop-in).
- Fix: `DownloadFrame` replaces IconTile in download rows — file-type
  gradient tile as the frame, cached source favicon inset on a white
  squircle inside it when already cached, else the file-type glyph.
  `rememberCachedFavicon` (SiteBadge.kt) reads only the in-memory
  FaviconCache, decided once per row → present from download start
  (QUEUED rows included), fixed LEADING_SIZE, zero layout jump, zero
  network. Private downloads always show the glyph (no source leak).
  Not media thumbnails. Island keeps its progress-ring badge by design.
- Tests: DownloadFrameTest (decision: cached→Favicon, none→Glyph,
  private→Glyph) added. Screenshot/device check pending.
- Commit: this commit · Next: FIX-06 (P3, last feature).

## FIX-12 — Global navigation crash audit (P0, highest priority)
- Status: 🟡 Implemented but unverified (device pending)
- Requirement: find shared root cause(s) behind Downloads/Settings/Wallet/
  Privacy-Dashboard back crashes; central fix; no blanket try/catch, no
  disabling system back, no "replace back with Home". See EVO_CRASH_REPORT.md.
- Root cause / files / approach: TBD.
- Acceptance: automated navigation regression coverage per reachable screen;
  dialogs→keyboard→sheet→previous destination ordering preserved.
- Tests: TBD. Results: TBD. Limitations: TBD.
- Commit: — · Next: audit now.

## FIX-13 — Hard reload & reload performance (P1)
- Status: 🟡 Implemented but unverified (device pending)
- Requirement: normal tap = efficient reload; long-press = Hard Reload
  (bypass HTTP cache where supported, keep cookies/auth/passwords/storage,
  restore cache behaviour after, no engine recreation, POST-safe, immediate
  feedback). Hard reload is for freshness, not claimed speed.
- Root cause / files / approach: TBD.
- Acceptance: WebView cache-mode tests; long-press action present.
- Tests: TBD. Results: TBD. Limitations: TBD.
- Commit: — · Next: audit in P1.

## FIX-14 — Background tab & network persistence (P1)
- Status: 🟡 Implemented but unverified (device pending)
- Requirement: stop over-aggressive suspension; distinguish focused / visible
  split / background / media / downloading / suspended / discarded; retention
  setting 5m/15m/30m/1h/until-memory-pressure (balanced default); protect
  split panes, active downloads/media, pinned tabs; graceful process-death
  recovery; never persist private content to ordinary restoration storage.
- Root cause / files / approach: TBD.
- Acceptance: lifecycle-policy unit tests; setting persisted + honoured.
- Tests: TBD. Results: TBD. Limitations: OS process management is external.
- Commit: — · Next: audit in P1.
