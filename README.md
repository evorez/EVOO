# EVO Browser

*Browse Evolved.*

**Author:** Evorez · **Contact:** [t.me/evorezlabs](https://t.me/evorezlabs)

A private Android web browser with an iOS-style glass interface, built on
Android System WebView with Jetpack Compose.

> **Status: early development (0.3.0).** Test builds are on the
> [Releases page](https://github.com/evorez/EVOO/releases). There is no signed
> release yet, and its automated tests run on emulators only. See
> [Platform limitations](docs/LIMITATIONS.md).

## Screenshots

| New tab | Glass toolbar | While reading | Menu |
|---|---|---|---|
| ![New tab page](docs/screenshots/new-tab.jpg) | ![Glass toolbar floating over an article](docs/screenshots/toolbar.jpg) | ![Toolbar shrunk to one row](docs/screenshots/toolbar-small.jpg) | ![Menu](docs/screenshots/menu.jpg) |

| Appearance | Tabs | Reader view | Ad-block test |
|---|---|---|---|
| ![Appearance settings](docs/screenshots/appearance.jpg) | ![Tab overview](docs/screenshots/tabs.jpg) | ![Reader view](docs/screenshots/reader.jpg) | ![adblock.turtlecute.org finding 130 of 130 blocked](docs/screenshots/ad-block-test.jpg) |

Taken on an Android 16 emulator by the automated tests.

## Features

**Browsing**
* One address and search bar with DuckDuckGo by default, custom search engines
  and keywords, voice search and optional suggestions.
* Tab overview as a grid, list or carousel, with named and coloured groups
  that fold away, previews, pinned and recently closed tabs, and session
  restore. A bar above the toolbar jumps straight to a group, and long-pressing
  a link can open it in the current group, a picked group, or a new one. Tabs left alone
  for five minutes (adjustable) give up their memory. Up to 99 tabs.
* Bookmarks with folders, tags and search; history by date or most visited; both
  export to JSON, and bookmarks to and from HTML. A reading list with offline
  articles.
* Reader view with text settings and read aloud; find in page; desktop site;
  print or save as PDF; save page; QR code; Home screen shortcuts.
* Download manager with pause and resume, which fetches parts of a file side by
  side when the server allows it; media controls, and picture-in-picture for any
  playing video.

**Privacy**
* Encrypted DNS (DoH or DoT) applied by EVO to pages, downloads and its own
  requests.
* Ad and tracker blocking with EasyList, EasyPrivacy, HaGeZi and AdAway lists,
  and a built-in one that works from the first page; element hiding.
* HTTPS upgrading, third-party cookie blocking, tracking-parameter removal and
  Safe Browsing, adjustable per site.
* Private tabs in an isolated WebView profile (where the installed WebView
  supports it).
* App lock and private-tab lock, privacy dashboard, clear browsing data, clear
  on exit.
* No accounts, telemetry or ads. [What EVO stores and sends](docs/PRIVACY.md).

**Make it yours**
* An optional first-run tour (external links open straight to the page), themes,
  any accent colour, interface sizes, adjustable gestures, and encrypted backup
  and restore.
* A start page with shortcuts, favourites and recent tabs, and your bookmarks,
  reading list and history one tap away, on a painted background or your own
  wallpaper.
* A liquid-glass toolbar in your choice of four styles: Island (the latest —
  the address over a capsule of buttons, floating on the page with nothing
  behind it), Floating (the old one-row glass pill), Dock (the old solid bar
  on the bottom edge) or Expanded (the old pill with a navigation row under
  its address). It shrinks while you read, turns light or dark with the page,
  and can be solid instead. It shows the connection, blocked requests and
  load time.
* The display's highest refresh rate, or the one you choose.

## Building

```sh
./gradlew :app:assembleDebug
```

Requires JDK 21 and the Android SDK. Android 8.0 or later. See
[Building and releasing](docs/BUILDING.md).

## Documentation

* [Architecture](docs/ARCHITECTURE.md)
* [Privacy](docs/PRIVACY.md) and [Security](docs/SECURITY.md)
* [Platform limitations](docs/LIMITATIONS.md)
* [Testing](docs/TESTING.md)
* [Building and releasing](docs/BUILDING.md)
* [Third-party notices](THIRD_PARTY_NOTICES.md)

## License

No license has been chosen for EVO's own code yet. Third-party components keep
their own licenses.
