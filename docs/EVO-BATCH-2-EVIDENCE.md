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
