# EVO Batch 2 Tracker — Repair & Functional Verification pass

Device testing of the Batch 2 delivery (fe75627) reopened all 30 requirements:
green CI had masked five real defects (adblock upgrade migration, homepage
search redirect, thick slider track, truncated headers, manifest Custom Tabs
service class) plus four functional gaps (PiP auto-pause gate, tap-anchored
popup growth, suspended-state persistence, password CSV import/export).
This pass repaired them (commits cdf08ee, 0a86dbd, 632a818 + stability regen)
and re-audited every requirement UI → state → implementation → observable
behaviour. Statuses below are deliberately separated:

- **FUNCTIONALLY VERIFIED** — observable behaviour proven by tests in this repo
  (unit policy/codec/migration tests, emulator suites).
- **IMPLEMENTED** — wired end-to-end in code and compiling/passing CI, but the
  user-visible behaviour still needs a physical device.
- **DEVICE-PENDING** — behaviour can only be judged on hardware (visuals,
  gestures, PiP, frame pacing, benchmark sites).
- **BLOCKED** — platform entitlement missing; see the passkey note on EVO2-18.
- **FAILED** — none outstanding after this pass.

## P0
- **EVO2-05** Background retention — FUNCTIONALLY VERIFIED (SuspensionPolicy
  unit tests: preset×memory-class caps, tier order) + repair: suspended-tab
  WebView state now persisted to disk on release (non-private only), so
  reopening after process death restores instead of reloading. Device feel
  DEVICE-PENDING.
- **EVO2-14** True simultaneous split — IMPLEMENTED (both panes resumed via
  SessionVisibility; policy unit tests) · DEVICE-PENDING.
- **EVO2-29** Tab management + drag fix — IMPLEMENTED (root-level drag ghost,
  long-press actions, multi-select) · DEVICE-PENDING.
- **EVO2-30** Cross-profile tabs/split — IMPLEMENTED (duplicateInProfile with
  rollback; per-profile WebView stores) · DEVICE-PENDING.

## P1
- **EVO2-10** Evo Shield — IMPLEMENTED. Root cause of the 6/130 (5%) device
  result found and fixed: upgraded installs kept a stored `enabledFilterLists`
  without `easylist` (serde defaults never apply to an already-stored field);
  one-time `filterListsV2` migration adds EasyList back, later explicit
  removals respected (unit-tested). Fresh-install probes still 21/21.
  Benchmark re-test DEVICE-PENDING — expected to move from 5% to normal
  EasyList coverage; no benchmark domains were touched.
- **EVO2-12** Mobile PiP auto-pause — IMPLEMENTED. `onStop` no longer gates
  PiP-eligibility on MediaCenter's possibly-stale `current` entry (that gate
  sent pause + WebView.onPause to the video sliding into PiP).
  DEVICE-PENDING.
- **EVO2-13** Quick PiP button — IMPLEMENTED. Button now shows for any video
  (portrait players reporting 0×0 no longer hide it); 0×0 falls back to a
  16:9 PiP window. DEVICE-PENDING.
- **EVO2-18** Password Manager — IMPLEMENTED (save prompt, unlock, fill,
  never-ask, settings page), CSV import/export added and unit-verified
  (Chrome shape out; Chrome/Firefox shapes in). **Passkeys BLOCKED**:
  embedded WebView routes WebAuthn only for the app's own linked domain
  (Digital Asset Links) or privileged browser apps; guarded
  `WEB_AUTHENTICATION_SUPPORT_FOR_BROWSER` enablement is in place so
  ceremonies work wherever the platform WebView grants it, but arbitrary-site
  passkeys on a non-privileged embed cannot be promised.
- **EVO2-20** Custom Tabs — IMPLEMENTED. Repair: the manifest declared the
  abstract `androidx.browser.customtabs.CustomTabsService` instead of our
  `EvoCustomTabsService`, so client binds could never succeed; fixed.
  Single-step back: external/custom tabs now persist `fromOutside` on the tab
  (was an in-memory map lost on process recreation) → Back at history root
  closes the tab and leaves in one step (BackPolicyTest).
  DEVICE-PENDING.
- **EVO2-25** Performance/FPS — IMPLEMENTED (window preferredDisplayModeId +
  WebView requestedFrameRate on configure; only display-reported rates
  offered). Actual pacing DEVICE-PENDING measurement.

## P2
- **EVO2-01** Homepage favourites — IMPLEMENTED (star-add in address bar;
  Favourites section) · DEVICE-PENDING.
- **EVO2-02** Expanding homepage search — IMPLEMENTED. Repair: the vestigial
  `onSearch → editing` redirect to the bottom address island is deleted
  structurally (parameter removed end-to-end); the pill expands in place
  with deferred focus request, its own suggestions and animation.
  DEVICE-PENDING.
- **EVO2-03** Rolling clock — IMPLEMENTED · DEVICE-PENDING.
- **EVO2-06** Download inline sliders — IMPLEMENTED (all four settings
  verified consumed by DownloadController) · DEVICE-PENDING.
- **EVO2-08** Remove info rows — IMPLEMENTED · DEVICE-PENDING.
- **EVO2-09** Private downloads — IMPLEMENTED (popup panel filter matches
  Downloads screen exactly; private records stay memory-only unless the
  keep-history opt-in is on) · DEVICE-PENDING.
- **EVO2-16** Evo Orbit — IMPLEMENTED · DEVICE-PENDING.

## P3
- **EVO2-04** Appearance glass sliders — IMPLEMENTED. Repair: pre-Batch-2
  geometry restored from git history (6dp thin Canvas track, accent fraction
  only — thick capsule track deleted); liquid glass moved to the thumb only
  (translucent bubble, specular highlight, tinted lower refraction,
  squash/stretch with spring release); solid white pill in High
  Contrast/Lite (glass fill ≥ 1). DEVICE-PENDING visual check.
- **EVO2-07** Liquid toggles — IMPLEMENTED · DEVICE-PENDING.
- **EVO2-11** About foreground links — IMPLEMENTED · DEVICE-PENDING.
- **EVO2-15** Evo Popup — IMPLEMENTED. Repair: popup growth now anchors to
  the tapped row (row-centre fractions drive both the scale origin and the
  animateContentSize alignment), for both popup-enabled sub-panels and the
  legacy full-page row mode; private-download isolation verified identical
  in popup and full page. DEVICE-PENDING.
- **EVO2-17** Toolbar HC toggle — IMPLEMENTED · DEVICE-PENDING.
- **EVO2-19** About settings icon — IMPLEMENTED · DEVICE-PENDING.
- **EVO2-21** High Contrast + Lite — IMPLEMENTED · DEVICE-PENDING.
- **EVO2-22** Elastic overscroll — IMPLEMENTED (settings/appearance elastic
  scroll) · DEVICE-PENDING.
- **EVO2-23** System theme correction — IMPLEMENTED (SYSTEM = Evo Light/Dark
  only, follows OS) · DEVICE-PENDING.
- **EVO2-24** Liquid collapsing headers — IMPLEMENTED. Repair: expanded
  titles may wrap to two lines at a 24dp inset (no more "Gestures and na…"),
  compact single-line in the toolbar, header clips cleanly while collapsing.
  DEVICE-PENDING.
- **EVO2-26** Glass to Settings — IMPLEMENTED · DEVICE-PENDING.
- **EVO2-27** Appearance cards — IMPLEMENTED · DEVICE-PENDING.
- **EVO2-28** Remove chevrons — IMPLEMENTED (last remaining Chevron() call
  removed; none left in app code) · DEVICE-PENDING visual.

## Navigation-gesture / toolbar-back regression (Phase 2 #17)
BackPolicy unit tests + full emulator suites pass on this HEAD; edge-swipe
and toolbar-back paths audited (no crash vector found; goBack is null-safe).
Physical gesture feel remains DEVICE-PENDING.
