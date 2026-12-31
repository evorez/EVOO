# EVO Batch 4 — 37-item tracker

Statuses allowed: FUNCTIONALLY VERIFIED / IMPLEMENTED — DEVICE VERIFICATION
PENDING / PARTIALLY VERIFIED / FAILED / BLOCKED / REMOVED AS REQUESTED /
PRESERVED — REGRESSION VERIFIED. Root causes are filled from code traces,
never assumed. Evidence rules per instructions: rule counts ≠ blocking,
counters ≠ video, `paused == false` ≠ video-only PiP, repository ≠ autofill,
modifier ≠ smoothness, setting ≠ frame delivery, green build ≠ success.

| ID | Requirement | User-reported defect | Root cause (traced) | Status |
|---|---|---|---|---|
| EVO4-01 | Homepage favourites hide/show | Preference doesn't fully hide section incl. heading/spacing | TBD (trace NewTabPage pref) | TRACING |
| EVO4-02 | Homepage search expands in place | Search must stay in homepage component, suggestions inside it | TBD | TRACING |
| EVO4-03 | Homepage clock size ~ greeting | Clock too small | TBD | TRACING |
| EVO4-04 | Thin slider + glass bubble thumb | (protected) | — | PRESERVED (verify) |
| EVO4-05 | Background tab retention | (protected) | — | PRESERVED (verify) |
| EVO4-06 | Download inline sliders | (protected) | — | PRESERVED (verify) |
| EVO4-07 | Liquid switches | Shake/vibrate, unnatural | TBD (Phase 5) | QUEUED Phase 5 |
| EVO4-08 | Information-row cleanup | (protected) | — | PRESERVED (verify) |
| EVO4-09 | Private download behavior | (protected) | — | PRESERVED (verify) |
| EVO4-10 | EVO Shield / adblocker (~5% real) | Synthetic probes pass, real browsing fails | TBD — full pipeline trace | TRACING |
| EVO4-11 | About foreground links | (protected) | — | PRESERVED (verify) |
| EVO4-12 | Video-only PiP | Whole browser/page in PiP; YouTube mobile-UA auto-pause | TBD — PiP architecture | TRACING |
| EVO4-13 | Quick PiP address-bar button | (protected) | — | PRESERVED (verify; interacts w/ EVO4-12) |
| EVO4-14 | True simultaneous split | Fails completely on device | TBD — lifecycle trace | TRACING |
| EVO4-15 | Evo Popup repair | Submenu must grow from tapped row (live rect, post-scroll) | TBD | TRACING |
| EVO4-16 | Remove Evo Orbit; Dynamic Island downloads | Ring around logo must go; island-only progress, % once | TBD | TRACING |
| EVO4-17 | High Contrast toolbar toggle | (protected) | — | PRESERVED (verify) |
| EVO4-18 | Password manager repair + mandatory auth | Import/export-centric screen; autofill missing; creds vanish on Back; no per-entry auth | TBD | TRACING |
| EVO4-19 | About app icon | (protected) | — | PRESERVED (verify) |
| EVO4-20 | Custom Tabs experience | (protected) | — | PRESERVED (verify) |
| EVO4-21 | Independent Lite × High Contrast | (protected) | — | PRESERVED (verify) |
| EVO4-22 | Elastic overscroll | Delayed, jumps | TBD (Phase 5) | QUEUED Phase 5 |
| EVO4-23 | SYSTEM theme behavior | (protected) | — | PRESERVED (verify) |
| EVO4-24 | Collapsing centered headers | (protected) | — | PRESERVED (verify) |
| EVO4-25 | Normal-mode performance | Lite fast, normal heavy | TBD (Phase 5, measured) | QUEUED Phase 5 |
| EVO4-26 | Settings search expands in header | Audit entry points | TBD | TRACING |
| EVO4-27 | Appearance expandable cards | (protected) | — | PRESERVED (verify) |
| EVO4-28 | Removed chevrons | (protected) | — | PRESERVED (verify) |
| EVO4-29 | Tab long-press actions | 5s hold doesn't reliably open actions | TBD — gesture arbitration | TRACING |
| EVO4-30 | Cross-profile containers | Duplicate-in-profile broken | TBD | TRACING |
| EVO4-31 | Browser search expands at own position | Audit entry points | TBD | TRACING |
| EVO4-32 | Toolbar Lite toggle | (protected) | — | PRESERVED (verify) |
| EVO4-33 | Lite rendering optimization | (protected) | — | PRESERVED (verify) |
| EVO4-34 | Per-destination scroll restoration | Back returns to top | TBD | TRACING |
| EVO4-35 | Release APK delivery workflow | (protected) | — | PRESERVED (verify) |
| EVO4-36 | Draggable address bar (new) | Long-press drag top↔bottom, snap, persist | NEW | QUEUED Phase 4 |
| EVO4-37 | Bookmark star to left of URL | Move from right to left inside bar | NEW | QUEUED Phase 4 |

## Phase 0 checkpoints (done 2026-12-31)

- Skills router PASS for Batch 4 task.
- External skills inspected + pinned: chrisbanes/skills `4eb304e`
  (Apache-2.0), android/skills `c3391a1` (Apache-2.0), google/perfetto
  ai-agents `ab05088`, hamen/material-3-skill `2c26c7f` (MIT).
  rock3r/android-ux-skills → 404 (verified twice); replaced by locally
  authored `.agents/skills/android-ux-motion/SKILL.md` (official docs +
  chrisbanes), integrated via evorez-ui-motion. No retries spent.
- Created: `MOTION.md`, `.agents/skills/evorez-ui-motion/SKILL.md`.
- Signing issue identified: release signing uses the committed public
  preview key (`gradle/evo-preview.p12`). No private credentials are
  configured (CI signed job skips by design). Batch 4 delivery keeps the
  established identity (no silent change) and documents the migration
  plan; it is NOT represented as secure production signing.

## Progress log

- Phase 0 complete. Entering Phase 1 traces (adblock pipeline first).
- Skill recovery: android-ux-motion created + integrated (master skill,
  MOTION.md, this tracker). Phase 1 traces so far: adblock pipeline reads
  correct statically (settings/policy/engine/download all sane) — E2E
  reproduction test pushed (`AdblockE2ETest`, run 53014413479: unit green;
  API 26 job infra-failed at SDK setup with 0 tests run; API 36 verdict
  pending). PiP: chrome suppression exists but page viewport fills PiP —
  crop-to-video needed. Split: visibility/suspension logic correct on
  paper; profilesSupported gates entry on older WebViews — stronger
  two-video evidence test planned.
