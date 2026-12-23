# Architecture

EVO is a single Android app (`app`) on top of small `core` modules. Logic that
doesn't need Android is plain Kotlin/JVM, so it is unit-tested without a device.

## Modules

| Module | Android? | Responsibility |
|---|---|---|
| `core/model` | no | Settings, records and URL parsing shared by everything else |
| `core/navigation` | no | Address-bar classification, search engines, URL display |
| `core/privacy` | no | Protection policy, HTTPS upgrading, tracking-parameter removal, Public Suffix List |
| `core/blocker` | no | Adblock-syntax parser, token-indexed matcher, cosmetic selectors, bundled baseline lists |
| `core/tabs` | no | Immutable tab state, reducer, groups, recently closed, session codec, suspension policy |
| `core/dns` | no | DoH/DoT lookups, the local DNS proxy, profile validation and resolver tests |
| `core/downloads` | no | Resumable HTTP transfer and safe file naming |
| `core/reader` | no | Readability extraction scripts, HTML sanitiser, reader page rendering |
| `core/backup` | no | Backup file format (with encryption) and Netscape bookmark import/export |
| `core/engine` | yes | Engine-neutral browsing interface and its WebView implementation |
| `core/data` | yes | Room database and DataStore settings |
| `core/designsystem` | yes | Themes, glass surfaces, icon set and Compose components |
| `app` | yes | UI, the browser view model, downloads, media, reader and blocking services |

## The browsing engine boundary

Everything above `core/engine` talks to `BrowserEngine`, `EngineSession` and
`SessionDelegate`, never to `android.webkit` directly. A session owns one page:
its state is a `StateFlow<PageState>`, and the delegate receives navigation,
window, permission, download and dialog events. `intercept` is called on network
threads and must be thread-safe.

`webview/` implements it with the system WebView plus AndroidX WebKit features
(multi-profile, document-start scripts, web message listener, algorithmic
darkening) when the installed WebView supports them. `capabilities` reports what
is available, and the UI adapts instead of assuming.

The WebView implementation is used rather than a bundled engine so the app stays
small and receives rendering-engine security fixes through Android's WebView
updates. The trade-offs are listed in [LIMITATIONS.md](LIMITATIONS.md). A
different engine would implement the same interface.

## App layer

* Hilt assembles the process-wide objects: `di/Modules.kt` provides what needs
  building, everything else has an injected constructor, and heavy objects are
  created on first use. `AppContainer` gathers them for Compose code, which has
  no constructor to inject into.
* `BrowserViewModel` owns the tabs and the live sessions. Tab state is an
  immutable `TabsState` changed only through `TabReducer`. Only a few sessions
  stay live (2, 4 or 7 depending on the performance preset), and background tabs
  untouched for a while (5 minutes unless changed) are given up earlier; both are
  saved and recreated when selected.
* `ui/browser/MovableToolbar.kt` lets the glass pill be carried around.
  `ToolbarPlacement` in `core/model` decides where it comes to rest: docked near
  the top or bottom, free anywhere else. Places are stored as thousandths of the
  usable screen, so they survive rotation. The dot reuses the same mover.
* `SessionFiles` persists normal tabs, their WebView state and thumbnails.
  Private tabs are never written to disk.
* The UI is Compose. `ui/EvoRoot.kt` hosts a small back stack of screens over the
  browser; `ui/browser` is the toolbar, address editor, menus and error pages.
  First-run completion lives in `BrowserSettings`; `ui/welcome` applies choices
  as they are made and is bypassed when an external link or a restored page opens.
* `core/designsystem` gives screens their iOS look: `GroupedList` draws the inset
  cards behind neighbouring rows, `GroupedItem` does the same for lazy lists, and
  `ScreenScaffold` has the large title that shrinks into the bar.

## Request pipeline

1. The address bar is classified as a URL, a search or an external link.
2. Top-level URLs have tracking parameters removed and are upgraded to HTTPS
   according to the protection level and per-site settings.
3. Every subresource, including service-worker fetches, is matched against the
   filter engine; blocked requests get an empty response and are counted.
4. Cosmetic rules are applied by a script injected into the page.

Certificate errors cancel the load; there is no "proceed anyway".

With a resolver chosen, `app/dns/EncryptedDns` starts `core/dns`'s `LocalProxy`
and points WebView at it with AndroidX's proxy override. The proxy resolves
names over DoH or DoT and tunnels the traffic.

## Storage

| Data | Where |
|---|---|
| Bookmarks, history, site settings, download records, saved articles | Room database `evo.db` |
| Settings | DataStore `evo_settings` |
| Tab session | `files/session/` |
| Downloaded filter lists | `files/filters/` |
| Offline articles | `files/articles/` |
| Tab thumbnails | `cache/thumbnails/` |

Android's automatic cloud and device-to-device backup is disabled for the app.
Data moves only through the explicit backup export.
