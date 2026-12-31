---
name: evorez-ui-motion
description: "EVOREZ master skill for Android UI motion quality and performance: coordinates Compose animation correctness, gesture/spring behavior, recomposition and frame performance, trace-based diagnosis, and Material-informed design review. Use for any animation, gesture, scrolling, popup/search expansion, switch/slider, overscroll, navigation transition, or frame-jank task in EVOREZ Android apps."
---

# EVOREZ UI Motion (master skill)

Reusable motion + performance standard for EVOREZ Android applications.
Implementation details of any single app (its design system names, token
values, component inventory) are supplied by that app's own docs (e.g.
`MOTION.md`); this skill defines the quality bar and the evidence each
change must produce.

## Coordinate these sub-skills

| Concern | Source skill | Use for |
|---|---|---|
| Animation API correctness | compose-animations (chrisbanes/skills @ `4eb304e`, Apache-2.0) | choosing AnimatedVisibility / animate*AsState / Transition / AnimatedContent; target-lambda identity; phased reads |
| Motion design quality | local `android-ux-motion` (authored in-repo; replaces the 404 rock3r/android-ux-skills) + internal `motion-principles`, `compose-motion`, `gestures`, `animation-vocabulary` | spring physics, velocity continuity, bubble deformation, gesture continuity, popup choreography, independent animation-quality review |
| Compose performance | jetpack-compose-performance (android/skills @ `c3391a1`, Apache-2.0) + internal `auditing-compose-performance`, `debugging-recompositions`, `tracing-recompositions-at-runtime` | recomposition/stability audit, lazy-list rules, phase deferral, allocation elimination |
| Trace diagnosis | perfetto (google/perfetto `ai-agents` @ `ab05088`) | recording traces, PerfettoSQL for jank/missed frames/main-thread blockers, before/after comparison |
| Design review | material-3 (hamen/material-3-skill @ `2c26c7f`, MIT) | typography/spacing scale, 48dp touch targets, tonal color pairing, contrast levels — inside the app's own identity |
| Release-mode proof | internal `testing-compose-in-release-mode`, `configuring-r8-for-compose` | measuring what users ship, not debug builds |

`rock3r/android-ux-skills` (referenced in Batch 4 instructions) returns
HTTP 404 (verified via api.github.com + git clone). Its responsibilities
are carried by the locally authored `android-ux-motion` skill — do not
retry the URL.

## Motion quality standards

1. **Immediate press response.** Deformation begins on pointer-down in
   the same frame; no debounce, no "click completed first" gating.
2. **Gesture continuity.** Drags track the finger 1:1 (with documented
   resistance curves only where physics requires, e.g. overscroll).
   Release velocity carries into the settle animation.
3. **Spring behavior.** Damped springs with at most a slight overshoot;
   no repeated oscillation, no rest-state jitter, no positional
   snapping. Rapid re-targeting (toggles, reversals) must be seamless.
4. **Interruption.** Every animation is interruptible/reversible:
   grabbing mid-flight, cancelling, or re-triggering never jumps.
5. **Anchored origins.** Expansions (popups, submenus, search) animate
   from the live rect of the element that triggered them, measured at
   trigger time (post-scroll positions included), with correct insets.
6. **Synchronization.** Multi-property changes from one state change
   use one `Transition`; content swaps render from the target lambda.
7. **Phased reads.** Animated values are consumed in layout/draw phase
   (`graphicsLayer`, `offset { }`, `drawBehind`), keeping parents out of
   per-frame recomposition.
8. **Reduced motion.** System/EVO reduced-motion settings remove
   deformation and overshoot while preserving instant, correct state.
9. **Lite/low-power modes.** Drop deformation, backdrop sampling and
   expensive compositing; keep layout, immediacy and comprehension.

## Performance standards

- Frame budgets as measured targets: 16.67 ms (60 Hz), 11.11 (90),
  8.33 (120), 6.94 (144). Report measured distributions (p50/p90/p95/
  p99, jank %, missed frames) from FrameMetrics/Perfetto on
  release/profileable builds; never claim FPS from code inspection.
- No per-frame allocations in hot paths; cache paths/paints/brushes
  (`drawWithCache`); defer state reads to layout/draw; keep lazy items
  keyed with `contentType`; propagate CompositionLocals once at the
  screen level; collect shared flows once.
- Backdrop/blur sampling (when the design uses it) is the first suspect
  for scroll jank: sample at reduced rate or on settle, share one
  recording across surfaces, and skip recording entirely when no
  surface will consume it (Lite Mode must skip it structurally).

## Visual regression checks

- Screenshot/record the changed paths (press, travel, settle, expand,
  overscroll, popup) on emulator/device; compare before/after.
- Assert end-states in tests (position at rest, no oscillation after
  settle window, expansion origin = tapped element rect).
- A modifier's presence proves nothing; behavior + pixels are evidence.

## Evidence requirements (gate for "done")

A motion/performance change is complete only with: (1) the production
path exercised (real UI, production settings), (2) before/after numbers
or frames where a perf claim is made, (3) skipped tests reported
separately from passed ones, (4) reduced-motion and Lite-mode paths
checked, (5) no weakened assertions to achieve green.

## Execution loop

UNDERSTAND → REPRODUCE → ROUTE SKILLS → READ SKILLS → RESEARCH →
IDENTIFY ROOT CAUSE → IMPLEMENT → BUILD → FUNCTIONALLY TEST → INSPECT
EVIDENCE → REPAIR → REVERIFY → CHECKPOINT → CONTINUE. Functional
repairs precede dedicated motion overhauls; motion work never papers
over a broken feature.
