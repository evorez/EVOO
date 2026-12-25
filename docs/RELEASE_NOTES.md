EVO 0.2.4-legacy.1 is the legacy restoration with the separate tab bar,
plus true fullscreen mode.

* **True fullscreen mode:** Settings › Appearance › Toolbar gains a
  **Fullscreen mode** switch ("Hide address bar, show only on tap").
  Turn it on and the address bar and toolbar start tucked away, sliding
  out over 250ms, with the system bars hidden along with them.
  Scrolling no longer moves the bars: a single tap anywhere on the page
  brings them back (springing back into place), and another tap tucks
  them away again. Leaving a website's fullscreen video keeps the bars
  tucked away, and a Back press first tucks away bars that a tap showed
  before it walks the page's history. Off by default; with it off,
  everything behaves exactly as before. (The first time the mode hides
  the system bars, Android shows its own "Viewing full screen" hint;
  the first tap dismisses that, the next tap toggles the bars.)
* **Tab bar (separate card):** Settings › Appearance has its own
  **Tab bar** section, apart from the toolbar. Turn it on and the open
  tabs appear in a glass pill of their own — same blur and transparency
  as the address pill — while the toolbar keeps whichever style and
  address pill you already had. The two are independent: any toolbar
  style can run alongside the tab bar, and each keeps its own place.
  In fullscreen mode the tab bar tucks away with the toolbar and
  returns on the same tap.
* **Tabs in the pill:** every open tab is a circle in the bar. Tap one to
  switch to it, × on the current tab closes it, and the + pinned at the
  end opens a new tab. The active tab is brought into view as you switch.
* **Move it to any edge:** hold the tab bar — by a tab itself, say — and
  drag. It docks to the nearest edge where you drop it: top or bottom
  lying along the screen, or standing upright along the left or right.
  Its position and height have their own controls in its card.
* **Package:** `in.evorez.evo` — the permanent build's package, so this
  file installs as an update over it and keeps your bookmarks, history
  and settings. No destructive database migration is involved.
* **Name and icon:** **Evo** with the current winged-emblem launcher icon.
* **Version:** `0.2.4-legacy.1` (versionCode 14), above the currently
  distributed build, signed with the same compatible preview certificate,
  so Android accepts it as an update.
* **Unchanged:** the original legacy UI, animations, navigation, settings
  and browser engine, and every existing toolbar style. No Workshop code
  was imported and nothing else was redesigned.

**Install:** on your phone (Android 8.0 or later), download the `.apk`
file below and open it. If you already have the permanent Evo build or an
earlier legacy build, install over it — do not uninstall first, or your
data will be deleted.

**Tested** on Android emulators, not yet on a physical phone. See the
[known limitations](https://github.com/evorez/EVOO/blob/{TAG}/docs/LIMITATIONS.md),
and please report problems under
[Issues](https://github.com/evorez/EVOO/issues).

`mapping.txt` is only needed to read crash reports; you do not have to download it.
