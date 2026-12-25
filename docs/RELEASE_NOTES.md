EVO 0.2.5-legacy.1 reworks fullscreen, the menu, site icons and the
settings layout, on top of the legacy restoration with the separate
tab bar.

* **Fullscreen, the calm way:** Settings › Appearance › Toolbar keeps
  its **Fullscreen mode** switch, now subtitled "Collapse toolbar,
  expand on tap". With it on, the address bar and toolbar collapse
  into a small glass pill at the bottom of the screen (lock icon plus
  the site name) and the page gets the room. Scrolling down tucks the
  toolbar away; scrolling back up never brings it back on its own —
  tap the pill and it springs out, tap the page or the toolbar itself
  and it tucks away again. Crucially, the system status and
  navigation bars stay visible at all times in this mode: nothing is
  hidden from Android, so your clock, battery and gesture bar are
  always there. Website-video fullscreen still behaves as before.
* **A proper browser menu:** the three-dot button now opens a small
  glass popup anchored just above it — it springs in from the button
  with a gentle scale and fade, and respects your transparency
  settings like every other glass surface. Rows carry a 20dp icon and
  a 14sp label: New Tab, New Incognito Tab (or the current profile's
  name), Bookmarks, History, Downloads, Find in page, bookmark
  add/remove for the page you're on, Share page, then toggles for
  **Desktop site** and the new **Dark mode**, a **Private DNS** row
  showing the current provider, Settings, and Exit at the very end.
* **Dark mode from the menu:** the toggle darkens light websites
  (using the WebView's own algorithmic darkening where available,
  with a CSS invert fallback) and switches the app's own glass theme
  between its light and dark match at the same time. It's the same
  switch as Settings › Appearance › **Darken light websites**, which
  now lives in the Theme section where it belongs.
* **Private DNS from the menu:** the row shows the provider EVO is
  currently using — System default, Cloudflare (1.1.1.1), Google
  (8.8.8.8) or AdGuard — and tapping it opens a short submenu to
  change it on the spot. This chooses the resolver for EVO's own page
  and download lookups; Android's Private DNS (which covers every
  app) is still under Settings › Privacy and security, where the
  full DNS settings now live at the end of the page.
* **Real site icons:** tabs, the tab bar, bookmarks, history and the
  home page speed dial now show each site's actual favicon — fetched
  once, kept in a session cache, with a generic globe whenever a site
  has none. No more first-letter avatars.
* **Tab bar pills, properly pill-shaped:** every indicator in the tab
  bar is a true capsule (radius = half the height) with at least
  16dp of symmetric horizontal padding, in the same liquid-glass
  material, and the active tab keeps its water-bubble style.
* **Settings, tidied:** Fullscreen mode sits in Appearance › Toolbar,
  Darken light websites in Appearance › Theme, and everything DNS —
  profiles, testing and Android Private DNS — in one place at the end
  of Privacy and security. No duplicate entries, no new sections.
* **Package:** `in.evorez.evo` — the permanent build's package, so this
  file installs as an update over it and keeps your bookmarks, history
  and settings. No destructive database migration is involved.
* **Name and icon:** **Evo** with the current winged-emblem launcher icon.
* **Version:** `0.2.5-legacy.1` (versionCode 15), above the currently
  distributed build, signed with the same compatible preview certificate,
  so Android accepts it as an update.
* **Unchanged:** the original legacy UI, animations, navigation and
  browser engine, every existing toolbar style, the glass renderer,
  picture-in-picture and profiles. No Workshop code was imported and
  nothing else was redesigned.

**Install:** on your phone (Android 8.0 or later), download the `.apk`
file below and open it. If you already have the permanent Evo build or an
earlier legacy build, install over it — do not uninstall first, or your
data will be deleted.

**Tested** on Android emulators, not yet on a physical phone. See the
[known limitations](https://github.com/evorez/EVOO/blob/{TAG}/docs/LIMITATIONS.md),
and please report problems under
[Issues](https://github.com/evorez/EVOO/issues).

`mapping.txt` is only needed to read crash reports; you do not have to download it.
