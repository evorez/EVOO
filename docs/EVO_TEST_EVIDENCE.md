# EVO Test Evidence & Verification Log

Rule (owner): never fabricate verification. Sandbox has no JDK/Gradle/
emulator — compile + device tests run in GitHub CI only. Local evidence =
grep/read audits + unit-test code written; CI results appended here with
run IDs. Physical-device items stay ⬜ until owner confirms.

## Baseline (pre-EVO task)

- Final prior-round CI `52286795332` @ `3bb4fd1`: SUCCESS.
  Unit/lint/APKs: 241 tests 0 failed (app 90, backup 12, blocker 17, data 2,
  designsystem 8, dns 17, downloads 10, engine 3, model 22, navigation 12,
  privacy 9, reader 7, tabs 32). API26 emulator: 65 tests, 0 failed, 12
  skipped. API36: 65/0/0. Debug APK (20,744,892 B) in run `apks` artifact:
  https://github.com/evorez/EVOO/actions/runs/52286795332
  (sandbox cannot download artifacts — EOF; link is the evidence).

## This task — audit evidence (2026-12-28, local)

Per-requirement confirmed findings are recorded in `EVO_REQUIREMENTS.md`.
No device available in sandbox; Android instrumentation runs only in CI.

## This task — new/changed tests (fill as implemented)

| Requirement | Test | Kind | Result |
|---|---|---|---|
| EVO-11 | BrowserSettings JSON roundtrip incl. hiddenHomeSections (core/model) | unit | ⬜ pending CI |
| EVO-09 | FREE→BOTTOM decode migration (core/model or data) | unit | ⬜ pending CI |
| EVO-03 | Empty/truncated update rejected; error sanitization mapping (blocker/app) | unit | ⬜ pending CI |
| EVO-12 | MoveToProfileTest (existing) | instrumented | was passing API36 @ baseline |
| EVO-13 | SplitProfileTest (existing) + rapid pane-swap regression | instrumented | ⬜ pending CI |
| EVO-20 | SettingsSearchTest (existing, updated expectations) | instrumented | ⬜ pending CI |

## CI runs (this task)

| Run | Commit | Result | Notes |
|---|---|---|---|
| (final stage only, per owner §24) | | | |

## Device-only verification pending (owner hardware)

- EVO-06 PiP: YouTube + HTML5 video enter/exit, play/pause action, position
  restore. Screenshot re-test (owner screenshot 4 scenario).
- EVO-08: Light/System/Dark live page repaint incl. split/private panes.
- EVO-10: slider feel at 60/90/120 Hz (no FPS claims without measurement).
- EVO-12/13: exact owner repro paths (overview move; split Profiles tap).
- EVO-17: Privacy/Terms expand + open document on device (no handler case =
  airplane-mode/no-browser-activity device rare; code path guarded).
- OpenRouter mining + Sepolia chains (prior round): still unverified.

## EVO-01..20 programme — CI evidence (2026-12-28)
- Run: https://github.com/evorez/EVOO/actions/runs/52319689339 @ 86b7235 — SUCCESS (all 3 jobs).
- Unit: 261 tests, 0 failed (app 102, blocker 19, model 25, data 5, tabs 32, dns 17, backup 12, navigation 12, downloads 10, privacy 9, designsystem 8, reader 7, engine 3).
- Emulator API 36: 65 tests, 0 failed. API 26: 65 tests, 0 failed (12 profile-gated skips).
- APKs built: debug 20,874,330 B; preview 4,414,994 B; release-unsigned 4,402,698 B (artifact "apks", run page).
- Filter-list URL check in CI passed for all primaries incl. AdGuard.
- Fixes during P4: missing imports/slider scope (aa44989), test syntax + stability
  baselines regen via temporary bot workflow (bbc8d12, 6d00bb6, removed 4ab5c9c),
  EVO-09/EVO-02 instrumented-test updates (0d9a16e), TestServer accept-loop race (86b7235).
- Still device-only: PiP visual, slider feel/TalkBack, overlapping gestures,
  OpenRouter/Sepolia/biometric live flows.
