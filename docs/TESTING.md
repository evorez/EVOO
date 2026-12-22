# Testing

## Unit tests

Pure Kotlin logic is tested on the JVM: URL classification, protection policy,
tracking-parameter removal, filter parsing and matching, tab state, session
encoding, DNS validation, lookups and the local proxy, resumable downloads,
backups and reader rendering.

```sh
./gradlew testDebugUnitTest test
```

## Instrumented tests

`app/src/androidTest` drives the real app on a device or emulator against a
small HTTP server on the device itself, so no network is needed.

| Class | Covers |
|---|---|
| `BrowsingTest` | Address bar, links, Back, history, links from other apps, session saving, error page |
| `FeaturesTest` | Downloads (including links that open tabs), reader view, bookmarks, tab overview and undo, media controls after leaving the app (pausing when headphones are unplugged), picture-in-picture from full-screen video |
| `PrivacyTest` | Private history and cookie isolation, screenshot blocking, ad and tracker blocking |
| `ScreensTest` | Every settings page, library screens, privacy dashboard, all themes, glass over a wallpaper |
| `ToolbarTest` | Blur of the page behind the pill (Android 12+), docking below pages with bottom bars, swiping between tabs and up to the overview |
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

* **build**: unit tests, Android lint, debug, preview and unsigned release APKs,
  and a check that every offered filter list is downloadable.
* **instrumented**: the tests above on API 26 and API 36 emulators, with
  screenshots of the main screens.

Results appear as annotations on each job; reports and APKs are uploaded as
artifacts.

## Manual checks

Before a release, check on a physical device:

* camera, microphone and location prompts, and file uploads;
* Secure DNS on Wi-Fi and mobile data, including switching between them;
* another app's music pausing and resuming around a video;
* app lock and private-tab lock with fingerprint and screen lock;
* fullscreen video, rotation and picture-in-picture;
* media controls in the notification with the screen off;
* read aloud in reader view;
* a large download: pause, resume, and finishing with the app in the background;
* Private DNS status with Private DNS off, automatic and set to a hostname.
