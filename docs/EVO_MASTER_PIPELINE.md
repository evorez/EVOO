# EVO Master Pipeline — Stability, Performance & Engine Update

Started: 2026-12-24 (owner brief: "PROJECT EVO — STABILITY, PERFORMANCE & ENGINE UPDATE")
Branch: `arena/c6434edf-evoo` (development). Never merge to main, never publish a
production release, never touch signing credentials without explicit owner permission.

## Mandatory loop per requirement

UNDERSTAND → ANALYSE → SELECT SKILLS → IMPLEMENT → VERIFY → RE-EVALUATE →
(checkpoint commit) → CONTINUE. No stopping after any phase; independent
blocked items never block the rest. No fabricated verification: compile-only
evidence is recorded as "implemented but unverified", never "verified".

## Execution order (owner §15)

- **P0 — Crash elimination:** FIX-12 (global navigation), FIX-03 (Downloads
  back crash), FIX-10 (Settings back crash), FIX-09 (tab-group crash),
  FIX-05 (Split View).
- **P1 — Performance & stability:** FIX-08 (selective adblock removal,
  tracker protection preserved), FIX-04 (instant navigation), FIX-13 (hard
  reload), FIX-14 (background tabs), FIX-01 (YouTube PiP).
- **P2 — Download engine:** FIX-07 (segmented downloader), FIX-02 (Dynamic
  Island visibility), FIX-11 (download source-logo frames).
- **P3 — Tab management:** FIX-06 (complete tab groups).
- **P4 — Integration, regression & delivery:** full diff re-audit (§17),
  single push of the dev branch, CI, APK + SHA-256 delivery (§18), final
  requirement-by-requirement report (§19).

## Supersessions (owner §00/§08/§05)

- FIX-08 supersedes all previous adblock requirements: advertising-specific
  blocking is **removed**; tracker protection **must remain**.
- FIX-05 supersedes the previous split-profile disable: the Split View menu
  contains **only** "Tabs" and "Split View Settings" — no profile controls.
  Normal (non-split) profile functionality stays intact.

## Verification reality (recorded honestly)

The sandbox has no JDK/Android SDK: local compilation is impossible.
Compilation, unit tests, lint and emulator tests run on GitHub CI at the
final push. Device-only behaviours (PiP on real YouTube, WebView timing,
gesture feel) cannot be verified here and are marked accordingly
(🟡 implemented-but-unverified) with the owner's device test requested in
`docs/EVO_PENDING.md`. Production wallet limitations remain as documented
(`customCryptoAudited:false`, `productionReleaseBlocked:true`) — untouched.

## File map

- `docs/EVO_FIX_TRACKER.md` — per-fix record (root cause, files, approach,
  tests, results, commit, status).
- `docs/EVO_CRASH_REPORT.md` — navigation-crash audit (FIX-12/03/10) and
  tab-group crash (FIX-09): hypotheses, evidence, fixes.
- `docs/EVO_DOWNLOAD_ENGINE.md` — download audit, architecture, benchmarks.
- `docs/EVO_TEST_EVIDENCE.md` — test runs and their actual outcomes.
- `docs/EVO_PENDING.md` — blocked/unverified items needing owner/device.
