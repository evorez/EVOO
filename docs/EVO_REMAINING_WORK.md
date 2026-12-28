# EVO Remaining Work (resume here)

Update this file at every commit. Status per requirement; next action first.

## Next action
P0 implementation: EVO-12 hardening + bottom profile selector → EVO-13 atomic
split sessions + chevron → EVO-17 About legal cards. Then P1…P4 per
`EVO_MASTER_PIPELINE.md`.

## Register

| ID | Status | Next action |
|---|---|---|
| EVO-01 | 🔧 | Rewrite AppMark to red wing; grep audit leftovers (favicon fallback, widgets) |
| EVO-02 | 🔧 | Delete WalletSettings promo block + manifest queries; title "Evo Wallet" |
| EVO-03 | 🔵 | Implement audit fixes (see EVO_ADBLOCK_AUDIT.md fix plan) |
| EVO-04 | 🔧 | Move Fullscreen-mode row to MediaSettings; index update |
| EVO-05 | 🔧 | DNS captions → values/info dialog |
| EVO-06 | 🔧 | BrowserScreen PiP-only rendering branch |
| EVO-07 | 🔧 | Wallet subpage caption/input pass |
| EVO-08 | 🔧 | Decouple darken switch from theme; verify reconfigureAll coverage |
| EVO-09 | 🔧 | FREE→BOTTOM migration; PositionRow Top/Bottom; remove free drag; fullscreen collapsed default |
| EVO-10 | 🔧 | 3-stop physics slider in ThemeSection |
| EVO-11 | 🔧 | Settings roundtrip unit test; fix if red |
| EVO-12 | 🔧 | Harden openInProfile; bottom profile selector in TabOverview |
| EVO-13 | 🔧 | Atomic split-session pair flow; chip chevron; hardening |
| EVO-14 | 🔧 | Clock in Greeting row (minute ticks) |
| EVO-15 | 🔧 | Card stroke in GroupedList + GroupedItem |
| EVO-16 | 🔧 | Regroup Appearance into unified card |
| EVO-17 | 🔧 | Expandable legal cards + exact URLs + safe open |
| EVO-18 | 🔧 | Owner card (asset already in repo: owner_portrait.jpg) |
| EVO-19 | 🔧 | Caption sweep per settings file (keep-list in EVO_REQUIREMENTS) |
| EVO-20 | 🔧 | Search toggle → trailing actions; index rebuild |

## Final stage (P4) checklist
- [ ] All 20 at 🟡 or ✅ (device items honestly ⬜-condensed to 🟡 with note)
- [ ] `git push origin arena/c6434edf-evoo` (only this branch)
- [ ] Watch CI run to completion; fix failures (stability dump regen via
      workflow pattern from `35a546b^` if signatures changed)
- [ ] Report: counts (20 = verified + implemented-unverified + incomplete +
      blockers), adblock before/after, PiP results, crash regressions,
      branch+commit, fresh debug APK artifact link from CI run
- [ ] No merge to main. No production release (wallet crypto audit blocker).
