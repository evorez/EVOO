# EVO Motion — project motion language

EVO's motion is part of its Liquid Glass identity: surfaces feel like
liquid glass — responsive to the finger, deformable under pressure, and
settling with soft, damped springs. This document is the project-specific
standard every animation in EVO must meet. It is informed by external
motion/performance skills (pinned revisions at the bottom) but written
for EVO; EVO's own design system (`EvoMotion`, the glass material,
`ElasticOverscroll`) remains the implementation home.

## Principles

1. **The finger leads, animation follows.** Gesture-driven motion tracks
   the pointer 1:1 (with resistance curves where physics demands), never
   plays a canned animation while the finger is down and the user has
   already moved on.
2. **Press deformation is immediate and reversible.** A press starts
   deforming on pointer-down, feels like compressing a bubble, and
   reverses cleanly if the gesture is cancelled — no delayed response,
   no snapping, no stuck intermediate states.
3. **Stretch along travel, squash perpendicular.** Moving thumbs and
   dragged surfaces stretch in the direction of motion and recover with
   a spring whose velocity continuity carries through release: the
   surface leaves the finger with the finger's velocity, not from rest.
4. **Springs settle once.** Damped springs may overshoot slightly (a
   liquid settle), but must not oscillate repeatedly, jitter at rest, or
   bounce on a timer. Resting state is perfectly still.
5. **Interruptibility is mandatory.** Any running animation can be
   grabbed, reversed, or re-targeted mid-flight without a jump-cut.
   Rapid toggling (switches) must stay smooth and continuous.
6. **Anchored deformation.** Elastic overscroll stretches content from
   its existing edge; it never detaches the page into a floating block
   and never leaves blank gaps or a second scroll effect at release.
7. **Expansion grows from its origin.** Popups, search fields and
   submenus scale/size-animate from the actual tapped element's rect —
   measured live, including after parent scrolling — never from a
   corner assumption or a stale position.
8. **Synchronized multi-property motion uses one transition.** When
   several properties (size, position, alpha, color) move together from
   one state change, drive them from a single `Transition`, not
   independent `animate*AsState` calls that can drift apart.
9. **Smallest API that fits.** Visibility → `AnimatedVisibility`;
   one property → `animate*AsState`; synchronized set → `Transition`;
   child size → `animateContentSize`; content swap → `AnimatedContent`
   (render from the target lambda, never captured outer state);
   gestures/imperative control → `Animatable`. Animated values are read
   in layout/draw phase (`graphicsLayer { }`, `offset { }`), not by
   recomposing parents every frame.
10. **Reduced motion is a first-class mode.** When the system or EVO
    settings request reduced motion, deformation and overshoot are
    removed; state changes still complete instantly and correctly.
11. **Lite Mode strips cost, not comprehension.** Lite keeps the same
    layouts and instant responses but drops deformation, blur sampling
    and expensive compositing. Motion quality in Lite = immediate,
    still, cheap.
12. **Performance is part of motion quality.** Animations must not
    allocate per frame, must not recompose unrelated subtrees, and must
    hold frame budgets (16.67 ms @60Hz, 11.11 @90, 8.33 @120, 6.94 @144)
    as targets measured on real runs — never claimed from code reading.

## EVO specifics (current bearings)

- Switches: bubble thumb — gentle compression on press, horizontal
  stretch in travel, spring settle with velocity continuity; color
  cross-fades with position. No jitter, no repeated bounce.
- Sliders: liquid lives only in the thumb (thin 6dp track); thumb
  stretches along travel, squashes under finger, springs back.
- Overscroll: anchored elastic stretch at list edges (top and bottom),
  resistance proportional to distance, velocity-aware release, smooth
  recovery to the exact prior scroll position.
- Search fields expand in place at their own position with keyboard
  focus acquired in the same frame the expansion starts.
- Popup submenus grow from the tapped row's live screen rect; the
  parent menu's scroll position is restored on Back.
- Address-bar dragging (EVO4-36): lift on long-press, finger-tracked
  movement honoring status/nav insets, snap to nearest top/bottom with
  spring settle, persisted.

## Evidence requirements

A motion claim needs observable evidence: instrumented tests asserting
end-state and continuity (e.g. thumb position sampled mid-flight and at
rest, no oscillation after settle), screenshots/recordings for visual
paths where the harness supports them, and frame-time measurements
(FrameMetrics/Perfetto) for performance claims. "Uses an animation
modifier" is not evidence.

## Sources (reviewed, pinned)

- chrisbanes/skills `compose-animations` @ `4eb304e` (Apache-2.0) — API
  selection, `AnimatedContent` identity, phased reads.
- android/skills `jetpack-compose-performance` @ `c3391a1` (Apache-2.0) —
  audit categories: state/stability, layout, lazy lists, animation
  phase deferral, effects/threading, graphics, memory.
- google/perfetto `ai-agents` branch @ `ab05088` — trace recording and
  PerfettoSQL jank/CPU analysis workflows.
- hamen/material-3-skill @ `2c26c7f` (MIT) — typography/spacing scale,
  touch targets, contrast pairing (applied inside EVO's glass identity,
  not as generic Material components).
- rock3r/android-ux-skills: referenced URL returns 404 (verified
  2026-12-31, re-confirmed on recovery). Replaced locally by
  `.agents/skills/android-ux-motion/SKILL.md`, grounded in the official
  Android Compose animation documentation (spring velocity continuity,
  Animatable, VelocityTracker/decay gesture patterns) and the verified
  chrisbanes compose-animations skill above; integrated into the master
  pipeline via `evorez-ui-motion`.
- Internal: `.agents/skills/evorez-ui-motion/SKILL.md` (master skill),
  `auditing-compose-performance`, `debugging-recompositions`,
  `testing-compose-in-release-mode`.
