# EVO2-25 — Performance notes (Batch 2)

## Background retention (EVO2-05)

How many tab sessions stay loaded is now resource-aware instead of a fixed
small cap. `SuspensionPolicy.maxLiveSessions(preset, memoryClassMb)`:

| Preset | Base cap | < 192 MB heap | ≥ 512 MB heap |
| --- | --- | --- | --- |
| Battery saver | 4 | 2 (half) | 6 (×1.5) |
| Balanced | 8 | 4 | 12 |
| High | 12 | 6 | 18 |

Floor of 2 always (selected tab + one more). The memory class comes from
`ActivityManager.memoryClass` at runtime; 256 MB is the assumed default
when it cannot be asked.

Eviction order in `toSuspend(live, maxLive, now)`: never selected, playing,
split-visible (`protected`) or downloading tabs. Of the rest, excess comes
first from tabs that are neither pinned nor recent, then pinned, then
recent (touched within `RECENT_WINDOW_MS` = 2 min); LRU inside each tier.
A pinned-and-recent tab is therefore the last background tab to give up
its loaded page. Idle suspension (Settings "suspend after N minutes") is
unchanged and still skips pinned tabs.

Covered by `SuspensionPolicyTest` (caps per memory class; tier order) and
`TabReducerTest` (battery-saver eviction picks the forgotten tab).

## Refresh rate (supported-only)

Settings → Performance now lists only rates the current display actually
reports (`DisplayModes.supported(...)` over `Display.supportedModes`):
System, each supported rate that maps to a named step (60/90/120 within
tolerance), and Highest only when the panel exceeds 120 Hz. A rate saved
on other hardware (e.g. 120 Hz chosen, then a 60 Hz display attached)
falls back to System and is rewritten once, instead of being promised.

`RefreshRatePolicy` still asks the window for the chosen display mode via
`preferredDisplayModeId` (same resolution only, never below 60 Hz where
avoidable), and tells the engine the frame rate on Android 15+.

## Glass cost guardrails

- High Contrast and Lite Mode force solid surfaces (`solidLook`): no blur
  backdrop captures, no glass shadows. Lite Mode exists for low-end
  hardware and battery; it is one switch next to High Contrast.
- "Apply to Settings" (EVO2-26) uses one screen-level backdrop for the
  whole Settings page — never per-card live captures.
- The liquid `EvoSlider`/`EvoSwitch` deformations are transform-only
  (scale/offset), disabled under reduced motion, and use the existing
  `EvoMotion.spatial` springs.

## Still device-only

- FPS diagnostic readings and refresh-rate switching feel on real panels
  (foldables, rotation, external displays) — `EVO-BATCH-2-PENDING.md`.
- Split-view dual-pane liveness counters (EVO2-14): the overlay freeze is
  fixed in code; simultaneous-run is by design app-level visibility —
  confirm both panes advance on hardware.
