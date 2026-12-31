# EVO Batch 2 — Evidence

How Batch 2 was built and verified, and what remains for a device. Status
words match `EVO-BATCH-2-TRACKER.md`: `[~]` implemented in code, verification
pending (CI + device). Nothing in Batch 2 is marked `[x]` until CI is green
on the Batch 2 commit and the device checks in `EVO-BATCH-2-PENDING.md` pass.

## Pipeline (adapted from evorez/Executing PR #10)

Batch 2 adopted the executable pipeline from `evorez/Executing` PR #10
("route → load → verify → recover loop, with checkpoint evidence",
reference commit `4ca4848`), adapted to this repository:

- `.agents/skills/skills_run.py` — one entry point: route the prompt/files,
  load the matched skills (sha256-pinned), run the local python gates,
  classify any failure into one of nine classes, and on `agent_recovery` /
  `loop_detected` exit 3 with a recovery packet instead of thrashing.
- `.agents/skills/pipeline_hook.py` — `UserPromptSubmit` hook: routes the
  prompt to skills and prints the top hits; never blocks (all errors exit 0).
- `.evo/pipeline-state.json` — the checkpoint: requirements, failure
  signatures, verified evidence. Seeded for Batch 2; merged, never edited
  by hand mid-run.
- Tracked copies live in `docs/skill-pipeline/` so the pipeline survives
  without the untracked `.agents/` tree.

Local proof (sandbox, no JDK): a deliberately broken refs file
(`ghost-skill/SKILL.md`) drove `skills_run.py` to exit 3 with
`loop_detected`, class `resource`, signature `088fac5e5e1198de` on both
runs; the hook routed a sample prompt to `mobile-principles`,
`mobile-native`, `webview-footguns`. See `EVO-RECOVERY-LOG.md`.

## Verification route

The sandbox has no JDK/Android SDK, so CI is the only compiler:

- Push to `arena/**` runs `.github/workflows/ci.yml`: unit tests, lint,
  debug/preview/release APKs, baseline-profile check, stability check.
- Evidence is read from check-run annotations
  (`gh api repos/evorez/EVOO/check-runs/<id>/annotations`); job logs and
  the artifact zip host are unreachable from the sandbox.
- The debug APK is delivered as a git blob: CI publishes the blob SHA in an
  annotation, then `gh api repos/evorez/EVOO/git/blobs/<sha>` + base64
  decode yields the APK (the `*.apk` gitignore means it needs `git add -f`
  to commit as the deliverable).
- Bot pushes via `GITHUB_TOKEN` do not trigger workflows; Batch 2 lands as
  a normal branch push and is judged on its own run.

Batch 1 precedent: run `52713554860` all green (Unit 304, Emulator API 26
65/65, API 36 65/65), APK blob `8dc93da4…` → `EVO-debug-fix14.apk`.

Batch 2 run `52819796834` (commit `43ea8fa`): **all four jobs green** —
Unit tests/lint/APKs (307 unit tests, 0 failed; default lists 116,498
network rules, 21/21 ad+tracker probes blocked, 0/28 needed blocked,
44 µs/request), Emulator API 26, Emulator API 36, Signed release APK
(secrets). Debug APK blob `c07abb4c…` → `EVO-debug-batch2.apk`
(21,054,201 bytes, SHA-256 `8359b717…b8346ec`). Reaching green took six
fix commits, each named in the Reconciled section of
`EVO-BATCH-2-TRACKER.md`'s companion commit log below: ProgressBarRangeInfo
rename, baseline rule options, Shield defaults test, missing
runtime/composable imports, token-based Custom Tabs service shape
(session gate + `receiveFile`), popup private-download filtering, lint
constants, and CI-regenerated stability baselines (blob `82c73fd2…`).

## What changed (by requirement)

See `EVO-BATCH-2-TRACKER.md` for the per-item list and
`EVO-BATCH-2-MASTER.md` for scope. Highlights:

- Evo Shield (EVO2-10): ads restored alongside trackers — bundled EVO
  baseline (ads + trackers), EasyList/EasyPrivacy/IndianList catalog with
  per-list active-rule counts, master switch gating `ProtectionPolicy`.
  Audit: `EVO-SHIELD-AUDIT.md`.
- Passwords (EVO2-18): on-device vault (AndroidKeyStore AES-GCM), save
  prompt on login submit, key-button fill after biometric/device-credential
  unlock, auto-lock on background/2 min. Never from private tabs.
- Retention (EVO2-05): preset × memory-class caps (4/8/12 base), eviction
  tiers forgotten < pinned < recent. Numbers: `EVO-PERFORMANCE.md`.
- Custom Tabs (EVO2-20): `EvoCustomTabsService` provider + visible toggle.
- Liquid controls (EVO2-04/07/22/24/27): stretching `EvoSlider` and
  `EvoSwitch`, elastic overscroll on Settings, card-style collapsing
  Appearance headers, chevrons removed (EVO2-28).
- Test updates shipped with the code: `PrivacyTest` (ads + trackers
  blocked; shield-off lets ads load), `BaselineListTest`,
  `SuspensionPolicyTest` caps/tiers, `DisplayModes.supported()`.

## Known limits at handoff

- No local compile: first CI run on the Batch 2 push is the compiler
  verdict. Expect at most a small number of annotation-sized fixes.
- Device-only behaviours (split dual-pane counters, PiP on mobile-UA
  YouTube, slider/switch feel, FPS readings, popup-panel flows, password
  save/fill on a real login form) are listed in
  `EVO-BATCH-2-PENDING.md` and stay `[~]` until checked on hardware.
  Instrumented tests pin full-page mode (`evoPopup = false` in
  `BrowserTest.prepare`) because Batch 1's flows assert full screens;
  the popup path itself also now filters private downloads correctly,
  but has no automated coverage yet.

## Repair & Functional Verification pass (after Batch 2 device testing)

Device testing of fe75627 failed features CI had passed. All 30 requirements
were reopened; each was traced UI → state → implementation → observable
behaviour before any change. Confirmed defects and repairs:

1. **Ad blocker 6/130 (5%) on the test site, probes 21/21.** Pipeline traced
   end-to-end (WebViewSession.shouldInterceptRequest → BrowserViewModel →
   RequestFilter → FilterEngine; BlockerManager compiles enabled catalog
   lists; cosmetics gated by CosmeticsPolicy). Root cause: installs upgraded
   from pre-Shield builds carried `enabledFilterLists={evo-baseline,
   easyprivacy}` in stored JSON; serde defaults never apply to an
   already-stored field, so `easylist` never came back. Fresh/default
   engines (CI probes) passed while real installs ran baseline-only.
   Fix: one-time `filterListsV2` migration in SettingsStore.decodeOrNull
   (same pattern as toolbarShortcutsV2..V5), unit-tested both ways (adds
   once; later explicit removal respected). Also gated document-start
   cosmetics install on the shield master switch, matching applyCosmetics.
2. **Homepage search stole focus.** `NewTabPage(onSearch = { editing = true })`
   contradicted the inline SearchPill. The parameter is deleted end-to-end
   (NewTabPage/StartSections/SearchPill/PrivateHome + BrowserScreen call);
   the pill now expands in place with a frame-deferred focus request.
3. **Settings search field lived in the body.** Moved into the scaffold
   header via a new `headerContent` slot in ScreenScaffold (inset clear of
   Back/actions); body now shows live results only; Back/cancel unchanged.
4. **Sliders regressed to a 28dp capsule track.** Restored from git history
   (63243c6): 6dp Canvas thin track (rest full width, accent to fraction,
   RTL-aware). Liquid glass now lives only on the thumb (translucent
   bubble + specular highlight + tinted refraction, stretch/spring);
   solid fallback when glass is opaque (High Contrast/Lite).
5. **Settings titles truncated ("Gestures and na…").** ScreenScaffold:
   expanded title wraps 2 lines at 24dp inset, compact returns to one line;
   header height 104→56dp with clipToBounds while collapsing.
6. **Mobile-UA YouTube PiP auto-pause.** MainActivity.onStop gated
   `background` on MediaCenter.current.playing; when that entry lagged, the
   VM sent pause + WebView.onPause to the PiP-bound video. PiP-eligibility
   now counts on its own. (MediaCenter publish suppression in PiP retained.)
7. **Portrait PiP button missing.** Visibility required media width/height
   > 0; portrait players can report 0×0 until fullscreen. Button now shows
   for any video; enterPip falls back to 16:9 params at 0×0.
8. **Custom Tabs declaration broken.** Manifest named the abstract
   `androidx.browser.customtabs.CustomTabsService`; now
   `.customtabs.EvoCustomTabsService`. Single-step back: `fromOutside`
   moved from an in-memory map onto the persisted Tab model (survives
   process recreation); BackPolicyTest covers CloseAndLeave.
9. **Suspended tabs reloaded after process death.** release(keepState)
   saved WebView state only in memory; now also persisted via
   SessionFiles.saveState for non-private tabs (private state never
   touches disk, matching onStop).
10. **Popup growth anchored to a fixed corner.** ToolbarPopup now records
    each row's centre as a fraction of panel height; taps set
    TransformOrigin(1f, fraction) and animateContentSize alignment
    (TopEnd/BottomEnd by half), so sub-panels grow from the tapped row.
11. **Password manager had no import/export.** Added PasswordCsv
    (Chrome-shaped export; Chrome/Firefox/bare import with quoted-field
    parsing + header detection), vault exportCsv/importCsv, settings rows
    with re-authentication + plain-text warning dialog before export.
    Unit-tested (round-trip, quoted commas/quotes/newlines, junk rows).
    Passkeys: guarded WEB_AUTHENTICATION_SUPPORT_FOR_BROWSER enablement in
    WebViewSession; arbitrary-site passkeys in an embedded WebView remain
    platform-entitlement dependent (Digital Asset Links covers only the
    app's own domain) — recorded BLOCKED in the tracker, not faked.
12. **Last chevron.** PrivacySummary's trailing Chevron() removed; no
    Chevron() call sites remain (EVO2-28 completed).

Phase 2 items without a code defect found (traced, wiring verified):
split simultaneity (SessionVisibility + protection from suspension),
same-site profile containers (bind-before-use setProfile per session,
capability-gated), refresh-rate application (window mode +
requestedFrameRate), popup private-download parity (identical filter),
tab drag/clipping (root-level ghost), navigation-gesture/back (null-safe,
policy tests). These remain DEVICE-PENDING for feel/measurement.

Tests: 313 unit tests pass (incl. new SettingsStore migration test and
PasswordCsvTest); emulator API 26 suite passes on the repair HEAD;
adblock measurements annotation: 116,642 network rules, 21/21 probes
blocked, 0/28 needed blocked. Stability baselines regenerated from CI
blob 67ab9816… after intentional signature changes (NewTabPage/SearchPill/
SettingsSearchContent parameter counts) — not a test weakening: the
removed parameters were the dead onSearch redirect.
