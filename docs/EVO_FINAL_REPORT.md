# PROJECT EVO — Stability, Performance & Engine Update — Final Report

Branch: `arena/c6434edf-evoo` · Code-final commit: `1a89e57` ·
CI run **52713554860**: Unit tests+lint+APKs ✅ · Emulator API 26 ✅ (65/65) ·
Emulator API 36 ✅ (65/65) · Signed-release job ✅ (skip, no secrets).
Debug APK: `EVO-debug-fix14.apk` (20,922,480 B) ·
SHA-256 `41c11ac2db7466ee96cb325c473821749b3ec4dd49f2991688c82139548c1f0f`.
No merge to main, no production release, no signing changes.

## Totals (reconciles to 14)

- **Verified with automated evidence: 5** — FIX-03, FIX-08, FIX-09, FIX-10, FIX-12
- **Implemented but unverified (device pending): 9** — FIX-01, FIX-02, FIX-04, FIX-05, FIX-06, FIX-07, FIX-11, FIX-13, FIX-14
- **Incomplete: 0**
- **Blocked: 0** (remaining items are owner-device checks, listed in EVO_PENDING.md)

"Verified" = acceptance covered by CI evidence (unit + instrumented +
lint + stability). Nothing was marked verified from compilation alone;
device-only behaviors (real YouTube player, gesture feel, download
throughput) stay 🟡 until the owner runs the APK (checklist in
`EVO_PENDING.md`).

## Per-requirement report

### FIX-12 Global navigation crash audit — ✅ Verified (06d049f, hardened 1a89e57)
- Root cause: scaffold arrows bypassed layer BackHandlers (Downloads/
  History); duplicate back dispatch unguarded.
- Fix: central `Navigator` — Boolean `back()`, 250 ms duplicate-pop guard
  **disarmed by `open()`** (a fast tap→back→tap→back cycle must not lose
  the second pop — found via ScreensTest on emulator, fixed).
- Evidence: NavigatorTest 7 cases; emulator suites green.

### FIX-03 Downloads back crash — ✅ Verified (06d049f)
- Same central fix + shared `closeTopLayer()` for Downloads/History.
- Downloads continue after leaving (controller/service-owned).

### FIX-10 Settings back crash — ✅ Verified (06d049f)
- Same Navigator + layer handling on every nested screen.
- Evidence: ScreensTest.everySettingsPageOpens passes on API 26 + 36.

### FIX-09 Tab-group crash on add — ✅ Verified (2c61b98, 746183d)
- Root cause: `move`/`undo` never re-ran `contiguousGroups` → duplicate
  Lazy header keys crash.
- Fix: regroup on move/undo, createGroup id dedupe, entries() emitted-set.
- Evidence: TabReducerTest FIX-09 cases + TabEntriesTest.

### FIX-08 Remove adblocking, keep tracker protection — ✅ Verified (876e317; tests updated bb1c337/c7ae1ad)
- Root cause/audit: ads and trackers shared catalog/engine; separated.
- Removed: ad lists (baseline now tracker-only "EVO Tracker Protection"),
  ads settings/counters/cosmetics/diagnostics/custom-rules compilation.
  Preserved: tracker lists, Privacy Dashboard, private DNS/HTTPS/cookies.
- Evidence: FilterEngineTest (trackers blocked, ads pass), SettingsStoreTest
  defaults, PrivacyTest instrumented (rewritten to FIX-08 spec).

### FIX-01 YouTube PiP — 🟡 Device pending (4e58c6f)
- Audit ruled out lifecycle re-pause, surface recreation, overlays, aspect.
- Best-evidence root cause: competing media sessions — EVO's framework
  MediaSession vs the mobile player's JS session (desktop ignores it).
- Fix: `MediaCenter.suppressPublish` during PiP; page session owns
  transport; no forced play()/UA hacks. HTML5 vs YouTube device check pending.

### FIX-02 Download Dynamic Island — 🟡 Device pending (c92c123)
- Island faded in place on Downloads screen (state preserved, touch/
  semantics off), restored on leave, no flicker/replay.
- Evidence: DownloadIslandVisibilityTest 3 cases. Device fade check pending.

### FIX-04 Instant navigation — 🟡 Device pending (cc797c6)
- `onNavigationAccepted` at tap time → instant URL/state, homepage
  dismissed, `navigatingTo` loading; download path already synchronous.
- Evidence: NavigationPolicyTest FIX-04 cases (rewrite case corrected in 35cfe58).

### FIX-05 Split View — 🟡 Device pending (6ba9768)
- Profiles removed from Split View menu (Tabs + Split View Settings only).
- Visibility-based session rule: visible pane never suspended by other's touch.
- Evidence: SplitStateTest + SplitProfileTest (rewritten: panes keep own
  tabs; global switch refused in split — deliberate pre-existing guard).

### FIX-06 Complete tab groups — 🟡 Device pending (d2e1deb)
- Added: persisted collapse/expand, atomic `place()` drag commits
  (cross-group join, drag-out ungroup, drop-below-last), `moveGroup`
  block reorder (LIST header drag + dialog moves), close-group with
  confirm + group-restoring undo (`closedGroups`), header hover
  highlight + haptics. Single source of truth via TabReducer.
- Evidence: TabReducerTest +6, TabEntriesTest +3. Drag feel device-pending.

### FIX-07 Download engine — 🟡 Device pending (e07179c)
- SegmentPlanner Auto/1/4/8/16/32 (adaptive 4 Wi-Fi/2 metered, 32 ceiling);
  206/Content-Range-only probing with single-stream fallback (Range-ignoring
  servers cannot corrupt); per-segment retry (3 tries, exp backoff+jitter,
  10-min deadline); queue (max-simultaneous, Wi-Fi-only, battery floor,
  storage precheck, speed cap); honest UI (measured speed/ETA/connections).
- Evidence: DownloadsTest 16 cases (planner, retry 503→206, deadline, 404).
- **Measurements: none claimed.** Throughput per connection count must be
  measured on device/network (EVO_PENDING #5). Known limitation: part URIs
  are memory-only (process-death resume re-fetches parts; output correct).

### FIX-11 Download frames — 🟡 Device pending (b0c6992)
- File-type frame with cached source favicon inside from download start;
  cache-only (no network/third-party), private-safe, fixed size, no jump,
  not media thumbnails.
- Evidence: DownloadFrameTest 3 cases. Device row check pending.

### FIX-13 Hard Reload — 🟡 Device pending (f0310de)
- Long-press reload sheet (address bar + split band): Hard Reload clears
  HTTP cache only (`clearCache(false)`), keeps cookies/auth/storage,
  restores cache mode; normal reload shows loading at tap; cosmetics
  evaluated once per document.
- Device check pending (incl. POST safety).

### FIX-14 Background tab retention — 🟡 Device pending (f1c6b1a)
- Lifecycle states documented; retention 5/15/30/60/"Until memory pressure"
  (default 15); downloading (blob-read) tabs protected; onTrimMemory-safe.
- Evidence: SuspensionPolicyTest +3. Device retention check pending.

## Aggregate evidence

- **Unit**: 304 tests green (app 123, core/downloads 16, core/tabs 48,
  blocker 19, data 5, designsystem 8, dns 17, engine 3, model 25,
  navigation 12, privacy 9, reader 7, backup 12). Two expectations were
  updated to deliberate spec changes (FIX-08 defaults/baseline; documented
  inline), none weakened to hide failures.
- **Instrumented**: API 26 ✅ 65/65 (12 skipped — old WebView lacks profile
  support), API 36 ✅ 65/65.
- **Lint + stability**: ✅ (baselines regenerated by bot `f9ec290`).
- **Emulator metrics** (real, from CI logs): tab-preview capture median
  0.07 ms (API 26) / 0.413 ms (API 36); address-bar scroll page movement
  ~289 px per swipe. Download throughput: not measured (see FIX-07).
- **P4 fixes during integration**: duplicate companion objects, misplaced
  `@Composable`, SegmentPlanner overflow guard, Navigator guard re-arm,
  stale instrumented tests vs FIX-05/FIX-08 (rewritten to spec).

## Skill pipeline (companion deliverable)

Router/verifier/hook scripts implemented and demonstrated end-to-end on an
isolated fixture (route → read → verify FAIL exit 1 → route failure →
fix → verify PASS exit 0). Evidence: `docs/EVO_SKILL_PIPELINE.md`,
scripts in `docs/skill-pipeline/`, checkpoint `docs/skill-pipeline-state.json`.
Host-side UserPromptSubmit activation remains pending live verification
(no hook host in this sandbox); the hook command itself is proven via stdin.

## Remaining owner actions

Run the delivered APK through the 9-point device checklist in
`docs/EVO_PENDING.md` (PiP watch, back gestures, split dual-pane use,
groups drag, download pause/resume + throughput notes, island/frames,
retention, tracker dashboard, instant nav + hard reload). No further
code changes are blocked on anything except that feedback.
