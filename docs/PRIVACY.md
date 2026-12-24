# Privacy

EVO has no accounts, telemetry, analytics, advertising or crash reporting. It
opts the embedded WebView out of usage-metrics upload
(`android.webkit.WebView.MetricsOptOut`). This page describes what stays on the
device and everything EVO itself sends over the network.

## What is stored on the device

| Data | Kept in | Cleared by |
|---|---|---|
| Browsing history | EVO's database | History screen, Clear browsing data |
| Bookmarks, reading list, offline articles | EVO's database and files | Deleting them |
| Open normal tabs and their back/forward state | EVO's files | Closing tabs; turning off tab restore |
| Recently closed tabs | EVO's files | Clearing history; turning off tab restore |
| Tab thumbnails | EVO's cache | Clearing the cache; turning off tab restore |
| Per-site settings and permission answers | EVO's database | Site settings, Clear browsing data |
| Cookies, site storage, HTTP cache | Android System WebView, inside EVO's sandbox | Clear browsing data |
| Settings, search engines, custom DNS resolvers | EVO's settings store | Settings |
| Downloaded files | Your Downloads folder (or the folder you choose) | Deleting the file |

Nothing is included in Android's cloud or device-to-device backup. The only way
data leaves in bulk is a file you export yourself: a backup (see
[SECURITY.md](SECURITY.md#backups)), or bookmarks and history as HTML or JSON.
Those last two are plain text that anyone holding the file can read.

**Clear on exit** runs the next time EVO starts fresh. Android gives apps no
reliable signal that they are being closed for good.

## What EVO sends over the network

* **Pages you open**, with the resources they request (minus anything blocked).
  Sites see your IP address as with any browser.
* **DNS lookups** go through Android by default. If you choose a resolver under
  Secure DNS, the host names of pages, downloads and EVO's own requests go to it
  over DNS-over-HTTPS or DNS-over-TLS, so it sees them and your IP address.
* **Searches** go to the search engine you select. The default is DuckDuckGo.
* **Do Not Track** and **Global Privacy Control** headers go out with pages opened
  from EVO's own interface. They are on by default; sites decide whether to
  honour them.
* **Voice search** opens your phone's own speech recogniser, which may send what
  you say to its provider. EVO receives only the text and never uses the
  microphone for it.
* **Search suggestions** are off by default. When you turn them on, the text you
  type in the address bar is sent to your search engine as you type, except in
  private tabs.
* **Filter lists** are downloaded over HTTPS from their publishers: by default
  EasyList, EasyPrivacy, HaGeZi Pro mini (through the jsDelivr network) and
  AdAway. If a publisher can't be reached, EVO asks for the same list from
  jsDelivr or GitHub. It re-checks a list at startup and every few hours, and
  downloads it again when its copy is more than four days old, unless automatic
  updates are off.
* **Safe Browsing** is Android System WebView's Google Safe Browsing service. It
  is on by default; Custom protection can turn it off.
* **Saving an article** for offline reading downloads its images.
* **Downloads** request the file with the cookies and referrer the site would
  receive from a normal browser.
* **DNS resolver tests** run only when you tap them.

EVO never fetches site icons from third-party services. Tabs and history use
lettered tiles.

Android System WebView is a separate system component with its own update
mechanism and privacy practices.

## Private tabs

Private tabs use a separate WebView profile, so their cookies, storage and cache
are isolated from normal tabs. Their history, session, thumbnails and download
records are never written to disk, permission answers are not remembered, and
screenshots are blocked by default. When the last private tab closes, the
profile's cookies and storage are deleted, and the profile itself is removed at
the next start. You can require your screen lock to view private tabs and the
list of what they downloaded.

This needs a WebView that supports multiple profiles. On older versions EVO says
private tabs are unavailable rather than imitating them.

Private tabs do **not** hide your activity from your network, your internet
provider, or the sites you visit. Files you download and bookmarks you add in a
private tab are kept.

## Protection levels

| Level | Blocks ads and trackers | Third-party cookies | Third-party scripts and frames | HTTPS |
|---|---|---|---|---|
| Standard | yes | allowed | allowed | tried first |
| Balanced (default) | yes | blocked | allowed | tried first |
| Strict | yes | blocked | blocked | required |
| Custom | your choice | your choice | your choice | your choice |

Standard, Balanced and Strict also remove common tracking parameters (such as
`utm_*` and `fbclid`) from addresses, hide ad placeholders, block pop-ups that
you didn't ask for, and use Safe Browsing. Custom starts from the Balanced
choices and lets you change each of these too. Turning blocking off for a site
stops ad, tracker, script and frame blocking there; the other protections stay
on.

## Android permissions

* **Internet, network state**: browsing.
* **Camera, microphone, location**: only when a page asks and you allow it.
* **Notifications, foreground services**: download progress and media controls.
* **Biometric**: the optional app and private-tab locks.
* **Install packages**: opening a downloaded APK. Android still asks you first.
* **Storage (Android 9 and older)**: saving downloads.
