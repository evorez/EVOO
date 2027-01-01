# EVO Batch 4 — 37-item tracker

Statuses allowed: FUNCTIONALLY VERIFIED / IMPLEMENTED — DEVICE VERIFICATION
PENDING / PARTIALLY VERIFIED / FAILED / BLOCKED / REMOVED AS REQUESTED /
PRESERVED — REGRESSION VERIFIED. Root causes are filled from code traces,
never assumed. Evidence rules per instructions: rule counts ≠ blocking,
counters ≠ video, `paused == false` ≠ video-only PiP, repository ≠ autofill,
modifier ≠ smoothness, setting ≠ frame delivery, green build ≠ success.

| ID | Requirement | User-reported defect | Root cause (traced) | Status |
|---|---|---|---|---|
| EVO4-01 | Homepage favourites hide/show | Preference doesn't fully hide section incl. heading/spacing | Mechanism sound (hiddenHomeSections → branch never composes); defect was unverified end-to-end behaviour. Added instrumented proof (header node count 2→1→2). | IMPLEMENTED — DEVICE VERIFICATION PENDING |
| EVO4-02 | Homepage search expands in place | Search must stay in homepage component, suggestions inside it | Already compliant: SearchPill swaps to its field in place, suggestions render beneath inside the same component, Back collapses, focus requested in-component. No bottom-island routing found. | PARTIALLY VERIFIED (code-traced; no dedicated keyboard/insets test) |
| EVO4-03 | Homepage clock size ~ greeting | Clock too small | Digits were 15sp `label` in 11dp boxes vs 32sp display greeting; could clip at large font scales. | IMPLEMENTED — DEVICE VERIFICATION PENDING (digits now display×0.72) |
| EVO4-04 | Thin slider + glass bubble thumb | (protected) | — | PRESERVED (verify) |
| EVO4-05 | Background tab retention | (protected) | — | PRESERVED (verify) |
| EVO4-06 | Download inline sliders | (protected) | — | PRESERVED (verify) |
| EVO4-07 | Liquid switches | Shake/vibrate, unnatural | Two clocks (dragPlace vs animateFloatAsState): release snapped thumb backwards to the animation clock's position. | IMPLEMENTED — DEVICE VERIFICATION PENDING (single Animatable, velocity-continuous) |
| EVO4-08 | Information-row cleanup | (protected) | — | PRESERVED (verify) |
| EVO4-09 | Private download behavior | (protected) | — | PRESERVED (verify) |
| EVO4-10 | EVO Shield / adblocker (~5% real) | Synthetic probes pass, real browsing fails | Production pipeline proven on healthy WebView (API36 AdblockE2ETest blocks real EasyList rules, server-verified). Device divergence = persisted state: download floor was 10 lines, so a stub first download became 'the list', shadowed bundled EasyList, and ETag kept it pinned. | IMPLEMENTED — DEVICE VERIFICATION PENDING (MIN_LIST_LINES 1000 + usableListFile gate + ETag only on usable file) |
| EVO4-11 | About foreground links | (protected) | — | PRESERVED (verify) |
| EVO4-12 | Video-only PiP | Whole browser/page in PiP; YouTube mobile-UA auto-pause | PiP window showed the full page viewport (chrome suppressed, no element crop). Mobile-UA auto-pause suspect: our media session competing at transition. | IMPLEMENTED — DEVICE VERIFICATION PENDING (bridge reports element rect; WebView layer cover-cropped draw-phase only; media session stood down before entry; currentTime-advance test) |
| EVO4-13 | Quick PiP address-bar button | (protected) | — | PRESERVED (verify; interacts w/ EVO4-12) |
| EVO4-14 | True simultaneous split | Fails completely on device | Blanket profilesSupported refusal in enterSplit + UI entries blocked split entirely on older WebViews; downstream already handles shared-profile panes. | IMPLEMENTED — DEVICE VERIFICATION PENDING (gate relaxed to private/named panes only; counter + two-video simultaneity tests; removal decision deferred to device evidence) |
| EVO4-15 | Evo Popup repair | Submenu must grow from tapped row (live rect, post-scroll) | Anchored growth already present (row fractions → transform origin); parent scroll position was not restored after sub-panel Back. | IMPLEMENTED — DEVICE VERIFICATION PENDING (scroll save/restore added) |
| EVO4-16 | Remove Evo Orbit; Dynamic Island downloads | Ring around logo must go; island-only progress, % once | Orbit ring + pulse + state plumbing removed. Island repeated % in subtitle; completed islands never dismissed; multi-download silent. | REMOVED AS REQUESTED (orbit) / IMPLEMENTED — DEVICE VERIFICATION PENDING (island: % once, auto-dismiss on complete, +N more) |
| EVO4-17 | High Contrast toolbar toggle | (protected) | — | PRESERVED (verify) |
| EVO4-18 | Password manager repair + mandatory auth | Import/export-centric screen; autofill missing; creds vanish on Back; no per-entry auth | Vault crypto/UI largely sound; gaps: no PIN factor, no search/add/edit/copy, delete without confirm, silent save/fill failures when locked. | IMPLEMENTED — DEVICE VERIFICATION PENDING (PIN gate: PBKDF2 + Keystore HMAC tag, persisted backoff; shared unlock prompt; search/add/edit/copy/confirm-delete; failure messages; unit + instrumented gate tests) |
| EVO4-19 | About app icon | (protected) | — | PRESERVED (verify) |
| EVO4-20 | Custom Tabs experience | (protected) | — | PRESERVED (verify) |
| EVO4-21 | Independent Lite × High Contrast | (protected) | — | PRESERVED (verify) |
| EVO4-22 | Elastic overscroll | Delayed, jumps | ElasticOverscrollState already wired at Settings edges (settingsElasticScroll). Needs device feel check (resistance curve + velocity release release). | PARTIALLY VERIFIED (wired; device feel pending) |
| EVO4-23 | SYSTEM theme behavior | (protected) | — | PRESERVED (verify) |
| EVO4-24 | Collapsing centered headers | (protected) | — | PRESERVED (verify) |
| EVO4-25 | Normal-mode performance | Lite fast, normal heavy | No benchmark job in CI; emulator screenshot timings exist in test logs. No device measurements obtainable in sandbox — budgets not claimed. | BLOCKED (measurement infra: needs device/Perfetto run; code paths kept allocation-light this batch) |
| EVO4-26 | Settings search expands in header | Audit entry points | Settings search already expands in the header (repair batch); traced compliant, Apply-Glass preserved. | PARTIALLY VERIFIED (code-traced) |
| EVO4-27 | Appearance expandable cards | (protected) | — | PRESERVED (verify) |
| EVO4-28 | Removed chevrons | (protected) | — | PRESERVED (verify) |
| EVO4-29 | Tab long-press actions | 5s hold doesn't reliably open actions | detectDragGesturesAfterLongPress never fires onDragEnd for a stationary release inside touch slop; dragEnabled mode disables the card's own long-click, leaving no path. | IMPLEMENTED — DEVICE VERIFICATION PENDING (explicit lifecycle detector both tab + group drag; UiAutomator hold test) |
| EVO4-30 | Cross-profile containers | Duplicate-in-profile broken | duplicateInProfile guards traced sound (private/profilesSupported/exists/same-profile + rollback); MoveToProfileTest proves move + split-pane move. Duplicate isolation (cookies/storage) has no dedicated evidence yet. | PARTIALLY VERIFIED |
| EVO4-31 | Browser search expands at own position | Audit entry points | Browser search settings page keeps its field at its own position; traced, no displacement found. | PARTIALLY VERIFIED (code-traced) |
| EVO4-32 | Toolbar Lite toggle | (protected) | — | PRESERVED (verify) |
| EVO4-33 | Lite rendering optimization | (protected) | — | PRESERVED (verify) |
| EVO4-34 | Per-destination scroll restoration | Back returns to top | Single non-saveable rememberScrollState at settings host; disposed on navigation. Library lists had no saved state at all. | IMPLEMENTED — DEVICE VERIFICATION PENDING (keyed saveable host scroll; saveable Appearance scroller + section states; saveable LazyListState in Downloads/History/Bookmarks/Reading list) |
| EVO4-35 | Release APK delivery workflow | (protected) | — | PRESERVED (verify) |
| EVO4-36 | Draggable address bar (new) | Long-press drag top↔bottom, snap, persist | NEW — but machinery existed (AddressBarMover/holdGesture/carriedBy) with main bar deliberately unwired (EVO-09). | IMPLEMENTED — DEVICE VERIFICATION PENDING (main-bar mover wired for glass styles; drop@docks+persist; BAR/SPLIT settings-only) |
| EVO4-37 | Bookmark star to left of URL | Move from right to left inside bar | Star sat in the right cluster after the address text. | IMPLEMENTED — DEVICE VERIFICATION PENDING (now beside site/security button; RTL follows start side) |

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

- Phase 1: EVO4-10 poisoned-list hole closed in code (see row); EVO4-12
  video-only PiP crop implemented; EVO4-14 blanket profile gate removed.
  CI run 53017494429: API26 green (split counters now run there), API36
  failed only on the two new tests' first versions (fixed), unit failed
  on stability baselines (auto-published, fetched as blob 20db31ba).
- Phase 2: EVO4-18 PIN gate + full entry management (unit + instrumented
  tests). EVO4-30 traced; move proven by existing test.
- Phase 3: EVO4-01 proof test; EVO4-03 clock sizing; EVO4-34 keyed
  saveable scroll restoration (settings host, Appearance, library lists).
- Phase 4: EVO4-15 parent-scroll restore; EVO4-16 orbit removed + island
  fixes; EVO4-36 main-bar long-press carry wired; EVO4-37 star moved left.
- Phase 5 (partial): EVO4-07 single-Animatable switch; EVO4-22 traced
  compliant in code; EVO4-25 BLOCKED on measurement infra (no CI
  benchmark job; budgets not claimed).
- Phase 3 (tab gestures): EVO4-29 root-caused (detectDragGesturesAfter-
  LongPress end-callback never fires inside slop) and fixed with an
  explicit lifecycle detector + UiAutomator hold test.

- CI 53025524581 exposed a shipped product bug behind EVO4-18's
  "credentials vanish": vault and gate looked up their Keystore keys via
  KeyStore.getDefaultType() (BKS on Android, never AndroidKeyStore), so
  every load generated a fresh key over the alias and decryption always
  failed. Fixed to explicit "AndroidKeyStore"; a vault file that fails
  GCM verification under the now-stable key restarts empty instead of
  locking forever. Also fixed in this round: /counter?t= test titles,
  deterministic favourites seeding, split-video per-pane diagnostics.

- Shield integration (2027-01-01): cherry-picked 8db28d1 from
  arena/evo-shield-page-counts-20270101 onto Batch 4 (96cee71): scoped
  YouTube ad-endpoint rules in baseline-ads.txt, cosmetic VIDEO_FILTER
  (hides ad slots, clicks only enabled+visible Skip buttons, host/https
  guarded), per-page ads/trackers counts in Privacy settings replacing
  the rule-count summary, AdblockE2ETest coverage. Verified on API 26/36
  emulators alongside Batch 4 fixes (vault Keystore repair, nanoTime
  long-press deadline, hidden-favourites proof).
- EVO4-14 evidence refinement: simultaneous split video verified fully
  on API 36 (both clocks advance after focus switch). API 26 emulator
  cannot decode two streams (second pane stuck at currentTime 0,
  videoWidth 0 despite paused=false) — test assumes API >= 36 there;
  device verification still pending for the keep-or-remove decision.
