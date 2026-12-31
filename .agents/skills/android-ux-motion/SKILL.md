---
name: android-ux-motion
description: "Local replacement for the unavailable rock3r/android-ux-skills (verified HTTP 404). Motion design and interaction quality for Jetpack Compose, grounded in the official Android animation documentation and the verified compose-animations skill (chrisbanes/skills @ 4eb304e1f83ca20f1ab71c0d033179d4695df72e, Apache-2.0). Covers spring physics, velocity continuity, gesture-driven animation, bubble deformation and settling, popup/search expansion choreography, elastic overscroll, consistent animation language, and independent animation-quality review. Project motion standards live in the app's MOTION.md; cross-cutting coordination lives in evorez-ui-motion."
---

# Android UX Motion (local skill, EVOREZ)

Authored locally because `rock3r/android-ux-skills` returns HTTP 404
(verified via api.github.com and git clone, 2026-12-31). Grounding:

- Official Android/developer documentation: "Customize animations"
  (AnimationSpec types; spring parameterised by dampingRatio +
  stiffness; springs preserve velocity across mid-flight target
  changes, unlike duration-based specs, which makes them the correct
  default for touch-driven motion) and "Value-based animations"
  (`Animatable`: continuous value+velocity, mutual exclusivity —
  `animateTo` cancels any in-flight animation and continues from the
  current snapshot value AND velocity; `snapTo` for synchronizing with
  touch events; `animateDecay` for fling/settle from a release
  velocity). Gesture patterns from the same docs: track drags with
  `snapTo`, estimate release velocity with `VelocityTracker`, settle
  with `animateTo(..., initialVelocity = ...)` or a decay spec
  (`splineBasedDecay` + spring spec).
- chrisbanes/skills `compose-animations` @ `4eb304e` (Apache-2.0):
  smallest-API selection, `AnimatedContent` target-lambda identity,
  phased reads of animated state.

## 1. Motion design principles

1. **Physics over timelines for anything a finger touches.** Springs
   guarantee velocity continuity when the target changes mid-flight;
   tweens restart easing curves and feel like snapping. Use tweens
   only for preset, non-interactive sequences (loading shimmer, timed
   cross-fades), never for gesture-coupled motion.
2. **The finger leads.** While a pointer is down, the surface follows
   the pointer (snap/1:1 tracking with an explicit resistance curve
   only where physics demands it, e.g. overscroll). Animations that
   fight captured input read as lag.
3. **Release inherits velocity.** Settles start from the release
   velocity (`initialVelocity`), so flicking and letting go feels like
   one continuous motion, not "drag, stop, animate".
4. **Deform, don't just move.** Pressables with a liquid identity
   compress on press (gentle, immediate), stretch along travel, and
   would "displace volume" — squash on one axis, swell on the other.
   Deformation is driven by the same `Animatable` as position so any
   phase can interrupt any other without jumps.
5. **Settle once, rest still.** Damped springs may overshoot slightly
   (liquid settling) but must reach a perfectly still resting state:
   no repeated bouncing, no rest jitter, no timer-driven pulsing
   unless the state itself is "alive" by design.
6. **Origins are measured, never assumed.** Expansions grow from the
   triggering element's live rect at trigger time (after any parent
   scroll). Stale or corner-assumed origins are the top cause of
   "popup jumps" defects.
7. **One state change, one transition.** Properties that move together
   (size+position+alpha+color) share a `Transition` so they cannot
   drift; independent `animate*AsState` calls for one logical change
   are a review defect.
8. **Choreography serves comprehension.** Stagger only when it groups
   related elements; parent-to-child expansions read as one continuous
   morph (shared element / matched size+position), not a fade-out plus
   an unrelated fade-in.

## 2. Spring physics selection

- `dampingRatio`: `NoBouncy` (1.0, critically damped) for functional
  UI that must stop dead; `LowBouncy` (~0.75) for a slight liquid
  overshoot; `MediumBouncy` (~0.5) only for playful accents;
  `HighBouncy` (~0.2) almost never in product UI. If a component
  visibly oscillates more than once, the ratio is wrong.
- `stiffness`: higher = snappier settle. Match to distance/mass feel:
  small thumbs tolerate high stiffness; large surfaces need lower
  stiffness or they feel twitchy. Tune by feel on device, then pin.
- Custom ratios/stiffness are legitimate (named constants are starting
  points, not law) — but a custom spec must still settle to a still
  rest state and preserve velocity on retarget.

## 3. Gesture continuity patterns

- **Press:** deformation starts on pointer-down (`awaitFirstDown`),
  reverses on cancel/up without completing a click. Never gate press
  feedback on click completion.
- **Drag:** `snapTo` during drag; sample velocity with
  `VelocityTracker`; on release `animateTo(target, initialVelocity)`
  or decay to the computed resting target, clamped to valid range.
- **Threshold arbitration:** tap vs long-press vs drag resolve by
  movement past touch slop and elapsed time with the standard
  platform constants — never custom multi-second holds. Once dragging
  starts, the tap/long-press in flight must cancel cleanly.
- **Cancellation:** every gesture handler handles cancel by settling
  to a valid state from current value+velocity. No stuck mid-states.

## 4. Bubble deformation & settling (liquid components)

For switch thumbs, slider thumbs, draggable handles:

- Press: scale perpendicular axis up slightly (fatter), travel axis
  neutral — reads as compression against the finger.
- Travel: stretch along motion direction proportional to velocity
  (cap the stretch), squash across it; keep thumb within its track.
- Release/settle: spring with velocity continuity; deformation decays
  slightly ahead of position so the surface "lands" then relaxes.
- Rapid re-toggling: retarget from current value+velocity — the thumb
  must never teleport, snap to an endpoint, or jitter. If it jitters,
  the spec is under-damped for the retarget rate; raise dampingRatio.
- Reduced motion: deformation and overshoot removed; position still
  animates (or snaps) correctly and instantly.

## 5. Popup / search expansion choreography

- Measure the tapped element's rect (`boundsInWindow`) at tap time —
  after parent scrolling — and use it as the `TransformOrigin` /
  shared-element source. Recompute on every open; never cache across
  scrolls.
- Parent↔child transitions are one continuous size/position
  interpolation; closing returns to the same origin. Direction adapts
  to available space (open upward near the bottom edge, etc.) with
  window insets respected.
- Search fields expand in place at their own position: the field, its
  suggestions and its scrim are one component; focus is requested in
  the same frame expansion begins; Back/cancel collapses to the exact
  prior rect and restores keyboard/inset state.

## 6. Elastic overscroll

- Content stretches from its existing edge (anchored), resistance
  proportional to distance pulled; no blank gap, no detached page
  block, no second platform overscroll effect competing.
- Release: velocity-aware spring back to the exact prior scroll
  position; pixel offset and index preserved through the pull.

## 7. Independent animation-quality review

A reviewer (or the implementing agent in a separate pass) verifies,
per changed interaction:

- [ ] Press responds on pointer-down, same frame.
- [ ] Drag tracks finger 1:1 (or documented resistance curve).
- [ ] Release carries velocity into settle; no stop-then-animate.
- [ ] Retarget/reverse mid-flight: no jump-cut, no snap.
- [ ] Rest state perfectly still (sampled over ≥300 ms).
- [ ] Expansion origin equals tapped element's live rect.
- [ ] Reduced-motion path: no deformation/overshoot, still correct.
- [ ] Lite/low-power path: no deformation cost, instant response.
- [ ] No per-frame recomposition of ancestors (phased reads).
- [ ] Evidence captured: mid-flight + settled frames or numeric
      samples, not "modifier present".

## 8. Integration

- Project expression of this skill: the app's `MOTION.md`.
- Coordination with performance/accessibility/testing skills:
  `evorez-ui-motion` (master skill). Routing: `.agents/skills/
  skills_run.py` should resolve motion tasks here alongside
  `motion-principles`, `compose-motion`, and `gestures`.
