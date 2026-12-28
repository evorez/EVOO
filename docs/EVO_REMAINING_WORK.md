# EVO Remaining Work (resume here)

Update this file at every commit. Status per requirement; next action first.

## Next action
P4 in progress: all 20 implemented locally (commits b042d28..9746d94 on
arena/c6434edf-evoo). Push, watch CI, fix failures, publish debug-APK link.
Device-only verifications remain honestly open (see bottom).

## Register

| ID | Status | Next action |
|---|---|---|
| EVO-01 | ✅ code (renders R.drawable.evo_logo; CI/device pending) | — |
| EVO-02 | ✅ code (promos + manifest queries deleted; title Evo Wallet) | — |
| EVO-03 | ✅ code (sanitized errors, integrity guard, backoff+mirrors, dedup, honest UI; tests added) | — |
| EVO-04 | ✅ code (Fullscreen row in Media; index moved) | — |
| EVO-05 | ✅ code (values + routing dialog) | — |
| EVO-06 | ✅ code (zero-reparent chrome suppression; PiP visual device-check pending) | — |
| EVO-07 | ✅ code (education Notes→InfoRow dialogs; warnings/status kept) | — |
| EVO-08 | ✅ code (decoupled switch + live reconfigure) | — |
| EVO-09 | ✅ code+tests (FREE retired, migration, dock-on-drop) | — |
| EVO-10 | ✅ code (1:1 drag slider, spring settle; feel device-check pending) | — |
| EVO-11 | ✅ code+tests (roundtrip test; corrupt payload preserved on next save) | — |
| EVO-12 | ✅ code (prove-then-close hardening; bottom profile selector) | — |
| EVO-13 | ✅ code (atomic splitSessions pair flow; chip chevron) | — |
| EVO-14 | ✅ code (minute-ticking greeting + glass clock pill, system 12/24h) | — |
| EVO-15 | ✅ code (0.7dp outline stroke in GroupedList + GroupedItem) | — |
| EVO-16 | ✅ code (one 'Address bar & tabs' card with subheads) | — |
| EVO-17 | ✅ code (expandable legal cards, exact evorez.in URLs, safe open) | — |
| EVO-18 | ✅ code (owner card w/ portrait asset) | — |
| EVO-19 | ✅ code (caption sweep; warnings/security kept visible) | — |
| EVO-20 | ✅ code (trailing search action; index audited) | — |

## Final stage (P4) checklist
- [ ] All 20 at 🟡 or ✅ (device items honestly ⬜-condensed to 🟡 with note)
- [ ] `git push origin arena/c6434edf-evoo` (only this branch)
- [ ] Watch CI run to completion; fix failures (stability dump regen via
      workflow pattern from `35a546b^` if signatures changed)
- [ ] Report: counts (20 = verified + implemented-unverified + incomplete +
      blockers), adblock before/after, PiP results, crash regressions,
      branch+commit, fresh debug APK artifact link from CI run
- [ ] No merge to main. No production release (wallet crypto audit blocker).

## Device-only verification (honestly open, none blocking code-complete)
- PiP visual check (EVO-06): inline video + split pane in PiP, playback continuity.
- Theme slider feel at 60/120 Hz + TalkBack slider actions (EVO-10).
- Overlapping-input gesture audit (thumb vs page scroll conflicts) on hardware.
- OpenRouter / Sepolia faucet / biometric unlock live flows (pre-existing).
- First compile of this whole stack happens in CI at P4 (sandbox has no
  JDK/Gradle); a static re-evaluation sweep fixed one missing import
  (heading() in About) before push.
