EVO 0.2.2-legacy.1 is the legacy restoration, plus a tab bar.

* **Tab bar (new style):** Settings › Appearance › Toolbar › Style now offers
  **Tab bar** — a glass pill like the address pill (same blur and transparency)
  holding your open tabs instead of an address. Tap a tab to switch to it, ×
  on the current tab to close it, and + at the end for a new tab.
* **Move it to any edge:** hold the tab bar and drag — it docks to the nearest
  edge where you drop it: top or bottom lying along the screen, or standing
  upright along the left or right edge. While reading it shrinks to the
  current tab.
* **Package:** `in.evorez.evo` — the permanent build's package, so this file
  installs as an update over it and keeps your bookmarks, history and settings.
  No destructive database migration is involved.
* **Name and icon:** **Evo** with the current winged-emblem launcher icon.
* **Version:** `0.2.2-legacy.1` (versionCode 12), above the currently
  distributed build, signed with the same compatible preview certificate, so
  Android accepts it as an update.
* **Unchanged:** the original legacy UI, animations, navigation, settings and
  browser engine, and every existing toolbar style. No Workshop code was
  imported and nothing else was redesigned.

**Install:** on your phone (Android 8.0 or later), download the `.apk` file
below and open it. If you already have the permanent Evo build or
0.2.1-legacy.1, install over it — do not uninstall first, or your data will
be deleted.

**Tested** on Android emulators, not yet on a physical phone. See the
[known limitations](https://github.com/evorez/EVOO/blob/{TAG}/docs/LIMITATIONS.md),
and please report problems under
[Issues](https://github.com/evorez/EVOO/issues).

`mapping.txt` is only needed to read crash reports; you do not have to download it.
