# Platform limitations

What EVO can't do, or does only partially, and why.

## Rendering engine (Android System WebView)

* Page rendering, JavaScript, media playback and DRM come from the WebView
  installed on the device, so behaviour and security patches depend on keeping it
  updated.
* **Stealth tabs need multi-profile support**, which only recent WebViews have.
  Older ones say stealth tabs are unavailable. Stealth cookies, storage and
  cache live in their own WebView profile, separate from Personal, and persist
  until browsing data is cleared; the stealth tabs themselves are not restored
  after the app restarts. Moving a tab between profiles carries its history
  across but not its sign-in: cookies belong to the profile left behind.
* **No browser extensions.** WebView has no extension support.
* **Tabs can share one renderer process.** If it crashes or Android kills it to
  free memory, the visible page offers to reload and other tabs reload when you
  return to them. Unsubmitted form input is lost.
* Only a few tabs stay live (depending on the performance setting), and those left
  alone for five minutes are suspended too unless you change that. They come back
  from saved state, which may lose unsubmitted input. Pinning a tab prevents it
  from being suspended for being idle.
* **Refresh rate is a request.** EVO asks for the display mode chosen in Settings,
  and on Android 15 and later for a matching rate in pages. Android decides, and
  battery saver or a hot phone can lower it.
* The load time runs from asking for a page to WebView reporting it finished, so
  pages that keep loading parts of themselves later look faster than they are.
* WebView can't display PDF files; they download and open in another app.

## DNS

EVO can look names up with an encrypted resolver (Settings, Secure DNS). WebView
has no resolver setting, so EVO sends pages through a small proxy inside the
app, which has limits:

* It covers pages, downloads and EVO's own requests. Other apps keep using
  Android's DNS; Android's **Private DNS** (Android 9+) covers every app.
* HTTP/3 isn't used while it is on.
* Local network names (such as `router` or `printer.local`) and IP addresses
  still go to Android.
* With DNS-over-HTTPS, the resolver's own name is looked up by Android.
* It needs a WebView that supports proxy override. Where it doesn't, Secure DNS
  says so and offers Private DNS instead.

## Content blocking

* WebView only lets apps intercept the **first URL of each request**. Redirect
  targets and WebSocket connections are not filtered.
* WebView doesn't say what kind of resource is requested; EVO infers it from the
  `Accept` header and file extension, so rules limited to one type can miss.
  Pings are only recognised from `<a ping>`: a rule aimed at pings alone doesn't
  stop `navigator.sendBeacon`.
* Rules that need response rewriting or page scripting (scriptlets, procedural
  cosmetic filters, `$csp`, `$redirect`, `$removeparam` and similar) are skipped
  rather than approximated.
* Adverts that come from the same servers as what you are watching, such as those
  inside YouTube videos, can't be told apart by address and still play.
* Without document-start script support (older WebViews), element hiding applies
  after the page starts to appear.

## Privacy

* No Tor or VPN, and no remote proxy. `.onion` addresses don't resolve.
* No anti-fingerprinting beyond presenting a standard mobile browser user agent.
* Sign-in cookies are allowed on the sign-in provider's own pages and pop-ups
  (Google, Apple and similar). WebView's third-party cookie switch is per tab,
  not per host, so a provider embedded as a cross-site iframe in another
  site's page can still be refused cookies while third-party cookies are blocked.
* Do Not Track and Global Privacy Control go out with pages opened from EVO's own
  address bar, bookmarks and tabs. WebView offers no way to add them to links
  followed inside a page or to its images and scripts.
* HTTPS upgrading skips local network addresses, non-default ports and `.onion`.
* Safe Browsing relies on Google's service through WebView.

## Features EVO doesn't have

* No cross-device sync. Move data with exported backups.
* No built-in password manager; Android's autofill service fills forms.
* No page translation.
* Parallel downloads ("2×" in the app) help where a server limits each
  connection, or on long routes. They can't exceed the speed of the network, and
  servers without partial requests still send one stream. Resuming needs partial
  requests too.
* Background playback and picture-in-picture depend on the website; some sites
  pause video when hidden. Picture-in-picture needs a WebView that reports
  playback; without it, only video in full screen can use it. Muted videos don't
  leave on their own when you go home. Videos inside a page's shadow DOM (as on
  Reddit) aren't seen unless they are in full screen.
* Audio focus (pausing for calls or other players) is left to WebView.

## Appearance

* Nothing is drawn behind the toolbar, so the page makes way for it: its end can
  be scrolled clear, and bars the page fixes to its bottom edge are raised. EVO
  looks for those every few seconds, so a late one can be covered for a moment.
  Pages that fill the screen exactly, or have JavaScript off, end above the
  toolbar, and the page's colour carries on below them.
* The strip behind the status bar takes the page's colour, read from its styles.
  Over a picture it falls back on the colour the site advertises.
* Glass picks light or dark from the page's colour at its lower edge, not from
  pictures passing under it. It evens out what shows through so labels stay
  readable.
* The browser keeps WebView's normal display path and refreshes the blur behind
  the toolbar only a few times a second while video is playing, to avoid
  flicker on hardware-composited surfaces.
* Menus and sheets are nearly opaque: some phones report that they blur behind
  windows, and don't.

## Android versions

| Feature | Needs |
|---|---|
| EVO | Android 8.0 (API 26) |
| Private DNS status | Android 9 |
| Glass blur | Android 12; earlier versions use a nearly opaque tint |
| Light bending at the rim of the glass | Android 13 |

## Testing coverage

Automated tests run on Android emulators (API 26 and 36), not on physical
devices. Camera, microphone and location prompts, biometric locks and read
aloud are not covered by automated tests (see
[TESTING.md](TESTING.md)).
