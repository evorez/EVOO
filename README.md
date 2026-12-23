# EVO Browser

*Browse Evolved.*

A private Android web browser with a calm, glass-like interface, built on
Android System WebView with Jetpack Compose.

> **Status: early development (0.1.0).** Test builds are on the
> [Releases page](https://github.com/evorez/EVOO/releases). There is no signed
> release yet, and it has not been tested on physical devices. See
> [Platform limitations](docs/LIMITATIONS.md).

## Features

**Browsing**
* One address and search bar with DuckDuckGo by default, custom search engines
  and keywords, and optional suggestions.
* Tab overview as a grid, list or carousel, with groups, pinned and recently
  closed tabs, session restore and automatic suspension of old tabs.
* Bookmarks with folders and HTML import/export, history, and a reading list
  with offline articles.
* Reader view with text settings and read aloud; find in page; desktop site;
  print or save as PDF; save page; QR code; Home screen shortcuts.
* Download manager with pause and resume; media controls and
  picture-in-picture.

**Privacy**
* Encrypted DNS (DoH or DoT) applied by EVO to pages, downloads and its own
  requests.
* Ad and tracker blocking with EasyList, EasyPrivacy and a small built-in list,
  plus element hiding.
* HTTPS upgrading, third-party cookie blocking, tracking-parameter removal and
  Safe Browsing, adjustable per site.
* Private tabs in an isolated WebView profile (where the installed WebView
  supports it).
* App lock and private-tab lock, privacy dashboard, clear browsing data, clear
  on exit.
* No accounts, telemetry or ads. [What EVO stores and sends](docs/PRIVACY.md).

**Make it yours**
* An optional first-run tour (external links open straight to the page), themes,
  any accent colour, interface sizes, adjustable gestures, a customisable new-tab
  page, and encrypted backup and restore.
* A floating glass toolbar that blurs the page behind it (Android 12+), in four
  styles. Hold the address and drag to leave it anywhere on the screen; double
  tap to shrink it to a dot, flick or tap the dot to get it back. It shows the
  connection, blocked requests, load time and a bookmark star.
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
