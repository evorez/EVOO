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

### Findings
TBD — filled during P0 audit. Central-correction candidates are recorded
here before any code changes, per the "no unrelated patches per screen" rule.

### Fix
TBD.

### Verification
TBD.

## FIX-03 — Downloads back crash
TBD (shares FIX-12 root-cause work; retains its own acceptance tests).

## FIX-10 — Settings back crash
TBD (shares FIX-12 root-cause work; retains its own acceptance tests).

## FIX-09 — Tab-group crash
### Reported symptom
Adding a tab to a group crashes the app.
### Hypotheses to verify in code
Duplicate/unStable tab IDs · mutation of the backing collection while a
snapshot is being observed · moving a tab between mode lists by the wrong
index space · dangling group reference after group deletion · persistence
racing UI state · grouping a tab while its page is still loading.
TBD — confirmed root cause recorded after audit.
