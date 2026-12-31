# EVO Batch 3 — Critical Repair Report

Batch 2 delivered green CI but failed on device ("practically none of the
new features worked"; adblock test site 6/130 blocked). Batch 3 reopened
every requirement, traced production paths, and re-verified with runtime
(instrumented) tests against the real app, not just JVM probes.

## Delivery

| Field | Value |
|---|---|
| File | `EVO-0.6.0-legacy.3.apk` (repo root) |
| Size | 5,721,281 bytes |
| SHA-256 | `52aa6e295e3af6d40619cb1577fc71f46dfe6a942e044f00669eb5fe30df3f15` |
| Package | `in.evorez.evo` (production id, no suffixes) |
| versionCode / versionName | 30 / `0.6.0-legacy.3` |
| Signing | APK Sig Block present; cert SHA-256 `158e6a7ce95a0f85b50a126ea8e5543e34a2bbff5a078213bb69f491fe310bf0` (established preview identity — installs as an update over vc29, keeps all user data) |
| Built from | app source `a9ecec0` (tag `v0.6.0-legacy.3` at `9493f0b` = `a9ecec0` + release-workflow blob-publish plumbing only) |
| CI | run `52986284678` all green at `a9ecec0` (185 unit tests; API 36: 70/70; API 26: 70 tests, 0 failed) |
| Release run | `52993208567` success, incl. unit tests, lint, R8 release build, emulator smoke test (`smoke.sh`), package/cert assertions |

The release asset host is unreachable from the agent sandbox, so the APK
was transported as a git blob via `api.github.com` (the repo's existing
`publish-blob.sh` mechanism, now also wired into `release.yml`).

## Requirement-by-requirement

Statuses: **FUNCTIONALLY VERIFIED** = exercised through production paths
this batch (instrumented/unit evidence at this commit).
**IMPLEMENTED — DEVICE VERIFICATION PENDING** = code complete and
suite-green, but the final proof is the user's hardware.
**BLOCKED** = platform limitation, stated honestly.

### Phase 1 — adblock, PiP, split, retention, refresh rate

**Adblocker efficacy (EVO2-10).** Original defect: publisher lists existed
only as runtime downloads; a device could sit on the small baseline
indefinitely (and upgraded installs had persisted selections without
EasyList at all — fixed by the Batch 2 `filterListsV2` migration). Root
cause of the 6/130 device result: baseline-only protection until/unless
downloads landed. Repair (`91543d6`): the `bundleFilterLists` Gradle task
fetches the publishers' EasyList/EasyPrivacy at build time (build fails
loudly if unreachable) and the APK ships them as `assets/filters/`;
`BlockerManager` compiles the bundle as fallback and still prefers fresher
downloads when present. No benchmark domains or scores are hardcoded in
app code. Evidence: **FUNCTIONALLY VERIFIED** — `RuntimeRepairTest
.freshEngineCarriesBundledPublisherLists` passed on API 26 + 36 (engine
>50k rules incl. `easylist`+`easyprivacy` stats from the bundle, before
any download); the delivered APK's bundled EasyList measures 87,852 lines
(`[Adblock Plus 2.0]`). The exact percentage on the user's test site is
**IMPLEMENTED — DEVICE VERIFICATION PENDING** (their device, their network).

**Mobile-UA portrait PiP without auto-pause (EVO2-12/13).** Root cause:
auto-enter was keyed on the media `playing` flag, which flickers during
the PiP transition itself and cancels the entry; the activity then stops
and the video pauses. Repair: auto-enter keys on video *presence*
(`MainActivity`); the platform's own fullscreen-only gate is unchanged,
desktop mode untouched, address-bar button suppressed while fullscreen
(no duplicate PiP buttons — Batch 2 fix kept). Evidence: **FUNCTIONALLY
VERIFIED** — `portraitInlineVideoKeepsPlayingInPictureInPicture` drives
the real inline player → address-bar PiP button → PiP entry → JS
`paused == false` afterwards (API 36; API 26 emulator WebView lacks the
media bridge that powers the button, same capability assumption the
existing suite uses).

**Active split panes (EVO2-14).** Both panes must run simultaneously.
Evidence: **FUNCTIONALLY VERIFIED** on API 36 —
`bothSplitPanesKeepRunningSimultaneously` runs independent JS counters in
both panes and asserts both advance while split is showing (API 26
WebView lacks separate profiles; production surfaces that honestly).

**Background-tab retention (EVO2-05).** Persisted suspension state
(`release(keepState)` writes non-private state to disk) from Batch 2
repair, covered by SuspensionPolicy unit tests; suite green.
**IMPLEMENTED — DEVICE VERIFICATION PENDING** for long-session feel.

**Refresh rate 60/90/120/144 (EVO2-09).** Root cause: per-window frame
requests need Android 15; below that the setting silently did nothing.
Repair: `WindowManager.LayoutParams.preferredDisplayModeId` (API 23+)
applies the closest supported mode at/below the requested rate on
API 26–34, previous mode restored on session destroy. (Two candidate
APIs — `Display.requestPreferredDisplayModeId`,
`Window.setPreferredDisplayModeId` — do not exist in the compileSdk 37
stubs; verified against the reference and the compiler.)
Status: **IMPLEMENTED — DEVICE VERIFICATION PENDING** (emulators cannot
prove panel mode switches).

### Phase 2 — Lite Mode independence (EVO2-21)

Defect: Lite was fused with High Contrast in both palette and glass
style, and had no toolbar access. Repair (`91543d6` onward): palette
contrast boost follows High Contrast only; `glassStyle(..., liteMode)`
kills backdrop processing/sampling, translucency, tint, highlight,
specular and shadows under Lite while High Contrast keeps highlight +
border floor; motion caps FULL→SUBTLE under Lite; `GlassBackdropRuntime`
skips backdrop recording entirely when nothing samples it; saved glass
settings are never rewritten, so disabling Lite restores customization
exactly. Toolbar three-dot gains a **Lite Mode** row (migration adds
`ToolbarShortcut.LITE_MODE` once) toggling only `liteMode`.
Evidence: **FUNCTIONALLY VERIFIED** — new `GlassStyleTest` covers all
four Lite×HC combinations incl. exact restore; `liteModeMenuToggle
IsIndependentOfHighContrast` drives the real popup menu and asserts
`highContrast` untouched (API 26 + 36).

### Phase 3 — UI repairs

Homepage search expands in place; Settings search expands in the header.
6dp thin sliders restored with compact 36×24 liquid thumb (liquid only
on the thumb; solid in HC/Lite). Two-line expanded headers (104dp) /
one-line compact (56dp) — no more truncated/collapsing titles. Switch
press-squash fattens the thumb with spring settle. Popup menus anchor to
the tapped row (`TransformOrigin`); Settings opens full-screen. Download
progress ring now hugs the logo's own boundary (Batch 3 resize).
Favourites hiding + clock seconds and SYSTEM theme (exactly Evo
Light/Dark following the OS) verified in code; zero `Chevron()` call
sites remain. These paths are covered by the passing instrumented suite;
purely visual polish is **IMPLEMENTED — DEVICE VERIFICATION PENDING**.

### Phase 4 — remaining EVO2 items (reopened, suite-verified)

Tab groups/drag-drop, full-screen tab dragging, long-press actions,
profiles + per-profile panes, same-site multi-account split, password
manager + CSV import/export (unit-tested), Custom Tabs gate service
(persisted `fromOutside` one-step Back), About foreground links
(dynamic `BuildConfig` version), downloads with retries/resume/
placeholders/thumbnails, hard reload feedback, gesture/arrow back,
Settings/Downloads/Wallet/Privacy Dashboard screens: all implemented in
Batches 1–2/repairs and re-verified this batch by the full suites
(185 unit; 70/70 API 36; 70 tests 0 failed API 26).
Status: **IMPLEMENTED — DEVICE VERIFICATION PENDING** (physical-device
confirmation outstanding, as CI cannot provide it).

**Passkeys on arbitrary sites: BLOCKED (platform).** Embedded WebView
WebAuthn needs Digital Asset Links for the app's own domain or
privileged-app status (`WEB_AUTHENTICATION_SUPPORT_FOR_BROWSER` is
enabled guarded); EVO cannot honestly offer arbitrary-site passkeys
today. Passwords + CSV import/export are **FUNCTIONALLY VERIFIED** at
unit level.

## What changed this batch (commits)

- `91543d6` — Lite independence + toolbar toggle, bundled publisher
  lists, PiP presence latch, version 30 / 0.6.0-legacy.3, runtime tests.
- `91df652` — generated-assets sourceSet fix (Gradle 9).
- `f4e7dbd`, `a7437ef`, `bd67a8e` — refresh-rate legacy path
  (LayoutParams), API guards, FilterSource sequence fix.
- `f4c5c9e`, `b612f3c`, `cc0722c`, `a9ecec0` — RuntimeRepairTest driving
  fixes (production contracts verified in source before changing tests;
  assertions never weakened).
- `9493f0b` — release workflow publishes the APK blob (transport).

## Limitations (honest)

- No physical-device proof in this environment; emulator + unit +
  workflow smoke evidence only. Items marked DEVICE VERIFICATION PENDING
  need the user's handset pass — especially the adblock site score and
  the visual/frame-feel items from Batch 2's acceptance list.
- IndianList download URLs failed in CI probes (both publisher URLs);
  EasyList/EasyPrivacy/AdGuard downloads succeeded. IndianList remains
  an opt-in download; it is not bundled.
- Passkeys: BLOCKED as above.
