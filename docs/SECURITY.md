# Security

## Web content

* Pages run in Android System WebView's sandboxed renderer, which receives
  security fixes through Android's WebView updates.
* Invalid TLS certificates always cancel the load. There is no "proceed anyway".
* Mixed content is never allowed.
* Only the system's certificate authorities are trusted; user-installed
  certificates are not.
* Pages get no file or content-provider access, and no native JavaScript
  interface. The one bridge, for media controls, only receives short JSON status
  messages, which are treated as untrusted input.
* EVO stops WebView from sending its package name to websites
  (`X-Requested-With`) where the installed WebView allows it.
* Pop-ups need a user gesture. A page that keeps opening dialogs can be muted.
* A file picker can't hand a page EVO's own private files, whatever it returns.
* Cleartext HTTP is permitted, as a browser must, but addresses are upgraded to
  HTTPS first (see Protection levels in [PRIVACY.md](PRIVACY.md)).

## Encrypted DNS

With a resolver chosen under Secure DNS, pages go through an HTTP proxy inside
the app, bound to a random address in 127.0.0.0/8. It requires a random password
that only EVO's process knows, so other apps can't use it. HTTPS stays encrypted
end to end: the proxy sees host names and ports, not contents. A name that can't
be looked up fails to load; it is never retried with Android's resolver. If the
proxy can't start at all, Secure DNS says so and Android's DNS is used.

## Leaving the browser

Links for other apps (`tel:`, `mailto:`, `intent:` and app schemes) always ask
first. Intents from web pages are restricted to browsable activities, cannot
name a specific component, and cannot carry `file:` or `content:` data.

## Downloads

* File names are sanitised so a server cannot choose a path.
* Programs and other risky file types get an explicit warning.
* Redirects from HTTPS to HTTP are refused.
* The referrer follows the `strict-origin-when-cross-origin` policy.

## On the device

* The optional app lock and private-tab lock use the system biometric or screen
  lock prompt. EVO locks again when you leave it, including into
  picture-in-picture, or two minutes after you leave it from its own file picker
  or camera.
* A private page's dialogs, questions, link menu and fullscreen video go away
  with its tab, so they never appear over normal tabs. The locks guard the interface; data at
  rest is protected by Android's own storage encryption.
* Private tabs block screenshots and recent-apps previews by default.
* Android auto-backup is disabled.
* The only exported component is the main activity, which accepts `http(s)` links,
  shared text and web searches.
* WebView remote debugging is enabled only in debug builds.

## Backups

Backups contain settings, bookmarks, site settings and, if you choose, history
and open normal tabs. They **never** include cookies, site storage, passwords or
private tabs. With a password they are encrypted with AES-256-GCM, using a key
derived by PBKDF2-HMAC-SHA256 with 600,000 iterations. A SHA-256 checksum
detects damaged files. Restoring keeps only `http(s)` bookmarks, history,
shortcuts, search engines and tabs.

## Passwords

EVO does not store passwords. Form filling is handled by the autofill service
you have chosen in Android.

## Releases

Release builds are shrunk with R8 and signed only from environment variables
(see [BUILDING.md](BUILDING.md)); no release key is stored in the repository.
The one exception is the `preview` build type, which signs with a committed,
public test key (`gradle/evo-preview.p12`) so published test builds install as
updates over earlier ones. That key only ever signs the separate `.preview`
app id, so it can never sign an update to the real app.
