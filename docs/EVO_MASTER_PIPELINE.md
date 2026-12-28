# Project EVO — Master Correction & Engine Upgrade Pipeline

Branch: `arena/c6434edf-evoo` (from `evo-legacy-development` @ `6b2ca0a`)
Started: 2026-12-28. Owner instruction: autonomous execution of EVO-01…EVO-20,
6-step pipeline per requirement (Understand → Analyse → Research → Implement →
Verify → Re-evaluate), no stopping between phases.

## How to resume (new session)

1. Read this file + `docs/EVO_REQUIREMENTS.md` + `docs/EVO_REMAINING_WORK.md`.
2. `git log --oneline -15` and `git status` — continue from the first ⬜/🔧 item.
3. Do not redo ✅ work. Local incremental commits only; push + remote CI only at
   the final implementation stage (owner §24). Never merge to main, no production.

## Pipeline log

| Phase | Scope | Status |
|---|---|---|
| Audit | Code audit per requirement (grep/read evidence in `EVO_REQUIREMENTS.md`) | ✅ 2026-12-28 |
| P0 | EVO-12, EVO-13, EVO-17 (crashes) | 🔧 in progress |
| P1 | EVO-03, EVO-06, EVO-04, EVO-08, EVO-09 | ⬜ |
| P2 | EVO-10, EVO-11, EVO-02 | ⬜ |
| P3 | EVO-01, EVO-05, EVO-07, EVO-14, EVO-15, EVO-16, EVO-18, EVO-19, EVO-20 | ⬜ |
| P4 | Full regression: push dev branch, remote CI, fresh debug APK link | ⬜ |

## Commit log (this task)

| Commit | What |
|---|---|
| (fill in as work lands) | |

## Verified baseline before this task

- HEAD `3bb4fd1`, CI run `52286795332` SUCCESS (241 unit tests, API26 65/0/12 skip,
  API36 65/0/0). Debug APK in that run's `apks` artifact (20,744,892 B).
- Prior-round invariants still in force (see `EVO_REQUIREMENTS.md` §Prior).

## Global constraints (owner)

- Preserve all user data: profiles, vaults, downloads, bookmarks, cookies, settings.
- Never fabricate verification; distinguish confirmed findings from hypotheses.
- Wallet: exclusively native Evo Wallet UI; never report unavailable balance as 0;
  preserve security warnings; unaudited hand-rolled ECC stays a production blocker.
- Adblock: respect licences; never execute downloaded code; honest rule accounting;
  never replace a healthy ruleset with empty/invalid/partial; no raw socket errors in UI.
- PiP: no play()-polling hacks; respect site restrictions/user pause.
- Branding: official red Evo wing logo only; names Evo / Project Evo / Evo Wallet /
  Evo Adblocker; onboarding title exactly "Welcome to Project Evo".
- Captions: rows = icon + title + trailing value/switch/chevron. Keep errors,
  warnings, values, accessibility text; education → info dialogs.
- Performance: no main-thread filtering, no per-frame recomposition for clock,
  no WebView reconstruction for theme/slider changes.

## Assets

- Owner portrait (image 7, verified visually 2026-12-28): copied + resized to
  `app/src/main/res/drawable-nodpi/owner_portrait.jpg` (720×720, 80 KB).
  Single replaceable asset for EVO-18. Original upload kept outside repo.
- Official logo: `app/src/main/res/drawable-nodpi/evo_logo.png` (red wing,
  transparent). Launcher foreground `mipmap-*/ic_launcher_foreground.png` is the
  same wing in safe zone. Central branding resource for EVO-01: `ui/AppMark.kt`
  must render this artwork (currently draws the obsolete black/blue mark).
