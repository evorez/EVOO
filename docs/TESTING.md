# Testing

## Unit tests

Pure Kotlin logic is tested on the JVM: URL classification, protection policy,
tracking-parameter removal, filter parsing and matching, tab state, session
encoding, DNS validation, lookups and the local proxy, resumable downloads,
backups, reader rendering and the per-page blocked count.

```sh
./gradlew testDebugUnitTest test
```

With `EVO_FILTER_LISTS` set to a folder holding `easylist.txt` and
`easyprivacy.txt` (CI downloads the current ones), `RealListsTest` also checks
that the default lists block ad and tracker requests but not the payment,
sign-in, CAPTCHA, CDN, embed and first-party requests sites need.

## Instrumented tests

`app/src/androidTest` drives the real app on a device or emulator against a
small HTTP server on the device itself, so no network is needed.

| Class | Covers |
|---|---|
| `BrowsingTest` | Address bar, links, Back, history (error pages stay out, latest titles), links from other apps, session saving, desktop sites, error page |
| `FeaturesTest` | Downloads (including links that open tabs), reader view, bookmarks, tab overview, carousel and undo, media controls after leaving the app (pausing when headphones are unplugged), picture-in-picture from a video in the page and from full screen (locking EVO), a large download over several connections and leaving full screen with the tab, tab preview timing |
| `PrivacyTest` | Private history and cookie isolation, screenshot blocking, private downloads behind the private-tab lock, ad and tracker blocking, blocked requests failing in the page, and adblock.turtlecute.org when it can be reached; first-party, third-party and hidden-element fixtures, and turning blocking off for a site |
| `ScreensTest` | Every settings page, the default-browser setting, library screens, the start page's lists, privacy dashboard, all themes, glass over a wallpaper, and first-run welcome |
| `ToolbarTest` | Blur of the page behind the address (Android 12+), raising a page's own bottom bar, ending full-height pages above the toolbar in their own colour, swiping between tabs and up to the overview, shrinking while scrolling and coming back, the address's page actions, the bookmark star and load time, and every material; `BrowserBackdropTest` covers when browser surfaces may be sampled |
| `DnsRoutingTest` | Pages resolving through a fake encrypted resolver, and EVO's error for unknown names |

```sh
./gradlew :app:connectedDebugAndroidTest
```

Each test is limited to four minutes. Tests that need multiple WebView profiles
or playback reporting are skipped where the installed WebView lacks them; on the
API 26 emulator (WebView 69) that is the private-tab and media tests.

## Continuous integration

`.github/workflows/ci.yml` runs on every push to `main` and `arena/**`, and on
pull requests:

* **build**: unit tests (including the real filter lists), Android lint, debug,
  preview and unsigned release APKs, and a check that every offered filter list
  is downloadable.
* **instrumented**: the tests above on API 26 and API 36 emulators, with
  screenshots of the main screens, then a smoke test of the `preview` APK (the
  release code, shrunk by R8): it opens a link, restores the tab after the app is
  killed, and reports cold start time and memory. The release workflow runs the
  same smoke test on the exact APK it is about to publish.

Results appear as annotations on each job; reports and APKs are uploaded as
artifacts. The API 36 job also records a short, animated welcome walkthrough
(`recordings/welcome-api36.mp4`) and publishes its blob reference in the job
summary; the same video is included in the emulator artifact. Animations are
re-enabled only for that capture, after the regular reduced-motion test run.

## Manual checks

Before a release, check on a physical device:

* camera, microphone and location prompts, and file uploads;
* Secure DNS on Wi-Fi and mobile data, including switching between them;
* another app's music pausing and resuming around a video;
* app lock and private-tab lock with fingerprint and screen lock, including
  after expanding a picture-in-picture window;
* fullscreen video, rotation and picture-in-picture;
* media controls in the notification with the screen off;
* read aloud in reader view;
* a large download: pause, resume, and finishing with the app in the background;
* Private DNS status with Private DNS off, automatic and set to a hostname.
