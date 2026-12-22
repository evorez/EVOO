# Platform limitations

What EVO can't do, or does only partially, and why.

## Rendering engine (Android System WebView)

* Page rendering, JavaScript, media playback and DRM come from the WebView
  installed on the device, so behaviour and security patches depend on keeping it
  updated.
* **Private tabs need multi-profile support**, which only recent WebViews have.
  Older ones say private tabs are unavailable.
* **No browser extensions.** WebView has no extension support.
* **Tabs can share one renderer process.** If it crashes or Android kills it to
  free memory, the visible page offers to reload and other tabs reload when you
  return to them. Unsubmitted form input is lost.
* Only a few tabs stay live (depending on the performance setting). Older ones
  are suspended and restored from saved state, which may lose unsubmitted input.
* WebView can't display PDF files; they download and open in another app.

## DNS

* **No per-app encrypted DNS.** WebView resolves names with Android's resolver
  and offers no way to replace it. Use Android's **Private DNS** (Android 9+),
  which covers every app. EVO shows its status, offers resolver hostnames to
  copy, and tests whether DoH and DoT resolvers are reachable.

## Content blocking

* WebView only lets apps intercept the **first URL of each request**. Redirect
  targets and WebSocket connections are not filtered.
* WebView doesn't say what kind of resource is requested; EVO infers it from the
  `Accept` header and file extension, so rules limited to one type can miss.
* Rules that need response rewriting or page scripting (scriptlets, procedural
  cosmetic filters, `$csp`, `$redirect`, `$removeparam` and similar) are skipped
  rather than approximated.
* Without document-start script support (older WebViews), element hiding applies
  after the page starts to appear.

## Privacy

* No Tor, VPN or proxy. `.onion` addresses don't resolve.
* No anti-fingerprinting beyond presenting a standard mobile browser user agent.
* HTTPS upgrading skips local network addresses, non-default ports and `.onion`.
* Safe Browsing relies on Google's service through WebView.

## Features EVO doesn't have

* No cross-device sync. Move data with exported backups.
* No built-in password manager; Android's autofill service fills forms.
* No page translation.
* Downloads use one connection each. Resuming needs a server that supports
  partial requests.
* Background playback and picture-in-picture depend on the website; some sites
  pause video when hidden.

## Appearance

* Live blur applies behind menus and sheets (some devices turn window blur off)
  and over the new tab wallpaper. Glass over web pages is tinted translucency: a WebView can't be sampled
  reliably for blurring.
* Edge refraction shows only over the new tab wallpaper, at High blur quality.

## Android versions

| Feature | Needs |
|---|---|
| EVO | Android 8.0 (API 26) |
| Private DNS status | Android 9 |
| Glass blur | Android 12; earlier versions use translucent tint |
| Edge refraction | Android 13 |

## Testing coverage

Automated tests run on Android emulators (API 26 and 36), not on physical
devices. Camera, microphone and location prompts, biometric locks,
picture-in-picture and read aloud are not covered by automated tests (see
[TESTING.md](TESTING.md)).
