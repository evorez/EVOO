# Batch 2 — Recovery log

Failure classes and recoveries worth remembering, from the skill pipeline
(`.agents/skills/skills_run.py`, adapted from evorez/Executing PR #10).
Exit 3 means "stop and recover", not "try again louder".

## Pipeline self-tests (sandbox)

- **Broken refs loop** — a refs file pointing at `ghost-skill/SKILL.md`
  failed twice with the same signature → `loop_detected`, class
  `resource`, signature `088fac5e5e1198de`. Correct behaviour: identical
  failure twice stops the loop and emits a recovery packet.
- **Stale negative fixture (Batch 1 carry-over)** — the Batch 1 negative
  fixture refs had already been repaired when first reused in Batch 2,
  so the first `skills_run.py` run legitimately passed. Lesson kept from
  Batch 1: negative fixtures must be freshly broken per test run.
- **Hook routing** — sample prompts routed to `mobile-principles`,
  `mobile-native`, `webview-footguns`; trivial prompts skipped; hook
  never blocks (all errors exit 0).

## Environment facts (do not rediscover)

- Sandbox has **no JDK/Android SDK**: CI annotations are the only compiler
  feedback, one error class per run. `gh run view --log-failed` EOFs;
  artifact zip host unreachable; APK delivery goes through git blobs
  (see `EVO-BATCH-2-EVIDENCE.md`).
- Bot pushes via `GITHUB_TOKEN` do not trigger workflows.
- Always grep/read the real file before patching; guessed anchors failed
  repeatedly in Batch 1 (tracker headers, `org.json` vs kotlinx,
  `"$script"` in tests needs `\$script`).

## Batch 2 implementation recoveries

- **TabOverview drag thumbnail (EVO2-29)** — translating the LazyGrid cell
  itself lets auto-scroll recycling remove it mid-drag; the thumbnail
  vanishes partway down the screen. Fix: cell goes invisible (gesture
  kept), a ghost `TabCard` at the root follows the finger.
- **Designsystem `Chip` has no `enabled` parameter** — bulk-bar chips were
  first written with `enabled = …`; converted to always-clickable chips
  whose empty-selection clicks no-op in the ViewModel guards.
- **FIX-12 guard regression (Batch 1, still binding)** — the duplicate-pop
  guard must be re-armed by `open()`; a guard that outlives a push eats
  legitimate fast backs.
- **androidTest stale strings** — copy changes (e.g. "Tracker Protection"
  → "Evo Shield") must grep *all* androidTest files; a stale tour entry
  in `ScreensTest` cost a full CI cycle in Batch 1.
- **Custom Tabs service** — `EvoApplication` exposes `container`, not a
  `viewModel`; the service reads `container.settings.customTabsEnabled`.
- **DisplayModes.supported() test** — fixture modes include a 720p/144 Hz
  mode and 119.88 Hz reports as 119 after `toInt()`; expectation written
  as `[144, 119, 90, 60]`.
- **Password capture honesty** — SPA logins without a form submit may not
  trigger capture; the code accepts this rather than polling/faking saves
  (documented in `PasswordScripts`).

## Standing do-not-reintroduce list (from Batch 1, still binding)

Pane profile switching; PiP WebView reparenting; external-wallet
promos/deep links; FREE address-bar position; hardcoded About versions;
adblock diagnostics/custom-rules UI; fake toggles with no backing field
(e.g. a "block cookie banners" switch).
