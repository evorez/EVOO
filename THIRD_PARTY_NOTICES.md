# Third-party notices

EVO includes or downloads the following third-party work. The same list is shown
in the app under **Settings › About EVO**.

## Bundled in the app

| Component | Version | Licence | Where |
|---|---|---|---|
| Mozilla Readability | 0.6.0 | Apache License 2.0, © 2010 Arc90 Inc | `core/reader/src/main/resources/evo/Readability*.js` (headers kept; `Readability.js` has three constructs rewritten for old WebViews, noted in the file) |
| Public Suffix List | commit `d729554e` (2026-12-21) | Mozilla Public License 2.0 | `core/privacy/src/main/resources/evo_public_suffix_list.dat` (comments removed) |
| AndroidX (core, activity, fragment, lifecycle, biometric, splash screen, DataStore, Room, WebKit) | see `gradle/libs.versions.toml` | Apache License 2.0 | Gradle dependencies |
| Jetpack Compose (UI, foundation, animation, Material 3) | Compose BOM, see catalog | Apache License 2.0 | Gradle dependencies |
| Kotlin standard library, kotlinx.coroutines, kotlinx.serialization | see catalog | Apache License 2.0 | Gradle dependencies |
| ZXing core (QR codes) | see catalog | Apache License 2.0 | Gradle dependency |
| Inter typeface | 4.1.1 (`InterVariable`, from npm `inter-ui`) | SIL Open Font License 1.1, © 2016-2018 The Inter Project Authors | `core/designsystem/src/main/res/font/inter_variable.ttf` (converted to TTF and subset to Latin, Greek, Cyrillic and symbols; no Reserved Font Name is declared) |
| EasyList & EasyPrivacy filter lists | current publisher releases, bundled at build time from easylist.to / easylist-downloads.adblockplus.org, refreshed by download at runtime | CC BY-SA 3.0 | fetched by the `bundleFilterLists` Gradle task into generated assets `filters/easylist.txt`, `filters/easyprivacy.txt` |
| Lucide icons | 1.95.0 (from npm `lucide-static`) | ISC, © Lucide Icons and Contributors; Feather-derived icons MIT, © 2013-present Cole Bemis | path data in `core/designsystem/.../EvoIcons.kt` |

The full Apache License 2.0 text, ZXing's notice for the Barcode4J code it
contains, the Inter font licence and the Lucide licence ship with the app
(Settings › About EVO, and `app/src/main/assets/licenses/`). The Mozilla Public License 2.0 is
at <https://mozilla.org/MPL/2.0/>.

## Downloaded at runtime (not redistributed)

Filter lists are fetched directly from their publishers when enabled, and stay
under the publishers' licences:

| List | Publisher licence |
|---|---|
| EasyList, EasyPrivacy, EasyList Germany/Spanish/China, Liste FR, Liste AR, IndianList, RU AdList | GPL-3.0 or CC BY-SA 3.0 (dual, at your choice) |
| AdGuard Base, Tracking Protection, Mobile Ads | GPL-3.0 |

EVO's own small baseline lists (`core/blocker/src/main/resources/evo/`) were
written for EVO.

## Test-only dependencies

JUnit 4 (Eclipse Public License 1.0), AndroidX Test, Espresso and UI Automator
(Apache License 2.0). They are not part of the released app.
