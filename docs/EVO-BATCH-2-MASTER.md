# PROJECT EVO — Batch 2 Master Plan

Branch `arena/c6434edf-evoo`, base = Batch-1 final (`63243c6`, CI all-green:
unit 304, emulator API26/36 65+65). No merge to main, no production release,
no signing changes. Sandbox has no JDK/SDK → compile evidence via final CI;
nothing marked verified on hope.

## Execution order (per directive, phases are order not approvals)
- P0: EVO2-05 retention, EVO2-14 split simultaneity, EVO2-29 tab drag/select, EVO2-30 cross-profile
- P1: EVO2-10 Evo Shield, EVO2-12 PiP, EVO2-13 Quick PiP, EVO2-18 Passwords, EVO2-20 Custom Tabs, EVO2-25 Performance
- P2: EVO2-01 Favourites, EVO2-02 Homepage search, EVO2-03 Rolling clock, EVO2-06 Download sliders, EVO2-08 Info rows, EVO2-09 Private downloads, EVO2-16 Evo Orbit
- P3: EVO2-04 Glass sliders, EVO2-07 Toggles, EVO2-11 About nav, EVO2-15 Evo Popup, EVO2-17 High Contrast toggle, EVO2-19 About icon, EVO2-21 HC+Lite, EVO2-22 Overscroll, EVO2-23 System theme, EVO2-24 Liquid headers, EVO2-26 Settings glass, EVO2-27 Appearance cards, EVO2-28 Chevrons
- P4: integration, CI, APK delivery

## Pipeline
Route (skills_route.py) → read SKILL.md → implement → verify (unit in CI,
local python gates here) → on failure classify + recovery packet
(skills_run.py exit 3) → agent fix → re-verify. Adapted from
evorez/Executing PR #10 @4ca4848; see EVO-SKILL style record in
EVO-BATCH-2-EVIDENCE.md. Checkpoint: `.evo/pipeline-state.json`
(also tracked summary in EVO-BATCH-2-TRACKER.md).

## Non-negotiables
Preserve data/profiles/wallet; tracker protection never regresses;
no fake metrics; no weakened tests (spec-driven test updates must be
explained inline); GPL code never copied (uAssets/AdGuard scriptlets
GPL-3.0 — rules LISTS are data with their own terms, engine code stays ours).
