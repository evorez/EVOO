# EVO Crash Report — navigation & tab-group crashes (FIX-12, FIX-03, FIX-10, FIX-09)

Owner reports (2026-12-24 brief): returning from Downloads or Settings via
Android system back gestures crashes the app; the in-app toolbar back arrow
occasionally crashes too. Adding a tab to a tab group crashes (FIX-09).
Wallet and Privacy Dashboard are listed as potentially affected (FIX-12).

No stack traces were supplied with the reports. Evidence below comes from
code audit; hypotheses are labelled as such and each fix carries regression
coverage so the class of failure cannot silently return.

## FIX-12 — Global navigation audit

### Audit checklist (owner §FIX-12)
Navigation controller · shared ScreenScaffold · BackHandler registrations ·
PredictiveBackHandler · back-dispatcher ownership · nested nav graphs ·
modal sheets/dialogs · transition animations · lifecycle state · invalid
back-stack entries · stale ViewModel references · disposed-composition
access · concurrent navigation requests · re-entrant callbacks · activity
recreation · session restoration.

### Findings (code audit, 2026-12-24)
No stack traces were supplied; the audit covered every BackHandler site and
the shared scaffold. Three defects explain the reported intermittency:

1. **Toolbar arrows bypassed layer interceptors (primary suspect).**
   `DownloadsScreen` and `HistoryScreen` registered BackHandlers for their
   sheets/dialogs/selection, but their `ScreenScaffold` back arrows called
   `nav.back()` unconditionally. Tapping the arrow with a sheet open popped
   the screen out from under the sheet: `EvoSheet` (a Dialog with a
   coroutine-driven exit animation, `core/designsystem/.../Sheet.kt`)
   was disposed mid-animation while its dismiss coroutine and window
   teardown raced the screen's AnimatedContent exit — the classic
   "occasionally crashes on arrow" shape. `BookmarksScreen` already did
   this correctly (arrow mirrors its handler), proving the pattern.
2. **Duplicate back dispatch had no guard.** With predictive back enabled
   (`enableOnBackInvokedCallback=true`), a completed gesture, a queued
   second press, or an arrow tap racing the system callback could each pop
   another screen while the previous transition was still composed —
   popping Settings out from under Downloads, etc. `Navigator.back()`
   popped unconditionally whenever size > 1.
3. **Handler priority was implicit.** Screen-local handlers rely on LIFO
   dispatcher order; Downloads registered dialog-then-selection handlers,
   so selection (visually *below* an open dialog) won when both were on.

Ruled out: stack underflow (`back()`/`home()` never remove the root),
`TitleState` fling animation (cancellation is graceful), settings search
(focus/IME code is null-safe), wallet (no own nav graph; covered centrally).

### Fix (central, in Navigator + the two screens)
- `Navigator.back()` now returns whether it popped and ignores a second pop
  within 250 ms of the previous one (monotonic clock; injectable for tests);
  `home()` arms the same guard. One action = one transition, always.
- Downloads/History: a single `closeTopLayer()` used by BOTH the system
  BackHandler and the scaffold arrow — dialogs/sheet first, then selection,
  then pop. Arrow and gesture can no longer diverge.
- No try/catch masking, system back untouched, predictive back stays on.

### Verification
- `NavigatorTest` (6 tests): root protection, single-pop, duplicate-dispatch
  guard, stack-never-empties under repeated backs, duplicate-open dedupe,
  home+guard. Runs in the final CI unit suite (no local JDK in sandbox);
  recorded in EVO_TEST_EVIDENCE.md once the run lands.
- Device: owner to hammer system gesture + arrow on Downloads/History/
  Settings (incl. with sheets open, rapid repeats) — see EVO_PENDING.md.

## FIX-03 — Downloads back crash
Covered by FIX-12: unified `closeTopLayer()` (dialogs/sheet → selection →
pop) for system back AND arrow; Navigator duplicate-pop guard. Own
acceptance: Downloads with sheet/dialog/selection open survives gesture,
button and arrow, rapid repeats included. Status 🟡 (device pending).

## FIX-10 — Settings back crash
Covered by FIX-12's central guard; Settings already mirrored its search
interceptor in the arrow. All nested pages share the one root handler +
Navigator, so the single-pop guarantee applies to every page (incl.
Wallet, shown in the audit to have no separate nav graph). Status 🟡.

## FIX-09 — Tab-group crash
### Reported symptom
Adding a tab to a group crashes the app.
### Hypotheses to verify in code
Duplicate/unStable tab IDs · mutation of the backing collection while a
snapshot is being observed · moving a tab between mode lists by the wrong
index space · dangling group reference after group deletion · persistence
racing UI state · grouping a tab while its page is still loading.
TBD — confirmed root cause recorded after audit.
