# EVO Pending — blocked & device-verification items

## Genuine external blockers (🔒)
- **Local compilation/testing**: sandbox has no JDK/Android SDK. All
  compile/test evidence waits for the final authorized CI push (§18).
  Work continues regardless; nothing is marked verified on hope.
- **Real-device behaviours**: YouTube PiP on mobile UA (real player),
  predictive-back gesture feel/cancellation, dual-pane WebView playback,
  download throughput on real networks/carriers, gesture-drag feel.
  Code + automated tests land; final judgement is the owner's device run
  of the delivered APK. Each item below names the exact device check.

## Owner device checks requested (on the delivered build)
1. FIX-01: YouTube video → PiP (mobile UA), watch 2–3 min, exit PiP,
   confirm no pauses/position loss; repeat with an ordinary HTML5 <video>.
2. FIX-03/10/12: system back gesture + toolbar arrow on Downloads and on
   every nested Settings screen, incl. rapid repeated back.
3. FIX-05: two live pages in split, alternate touches/scrolls, video in one
   pane while scrolling the other.
4. FIX-09/06: create group ("Work"), add tabs (menu + drag across),
   collapse/expand via header tap, long-press-drag a header to reorder
   (LIST), rename/recolor via Edit, Close group → confirm → Undo restores
   the group intact; restart app, confirm groups/tabs/collapsed intact.
5. FIX-07: download a large file (note speed + connections), pause/resume,
   kill app mid-download, resume; Wi-Fi-only toggle on mobile data.
6. FIX-02/11: start download on a page → Island shows; open Downloads →
   Island gone; back → Island back; rows show framed source logos instantly.
7. FIX-14: set retention (e.g. 5 min), switch tabs, minimize app, return —
   page/scroll/form state intact; private tabs never restored as normal.
8. FIX-08: visit a tracker-heavy site → Privacy Dashboard still shows
   tracker counts; confirm no "Evo Adblocker" entry remains in settings.
9. FIX-04/13: tap links/new-tab → immediate UI response; long-press reload
   → hard reload with cookies/session intact.

## Pre-existing documented limitations (unchanged by this update)
- Wallet: `customCryptoAudited:false`, `productionReleaseBlocked:true`
  (hand-rolled ECC unaudited) — not touched, still a production blocker.
- Real-key signing secrets unset (owner paused setup); builds use the
  committed preview test key only. No production release in this update.
- Adblock Gate-1 diagnostics logger: superseded by FIX-08 removal
  (ads no longer blocked; tracker diagnostics remain in Privacy Dashboard).
