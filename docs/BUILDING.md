# Building and releasing

## Requirements

* JDK 21
* Android SDK with platform 37.2 (Gradle downloads missing SDK parts when
  licences are accepted)
* The included Gradle wrapper; versions are pinned in
  `gradle/libs.versions.toml`

## Build types

| Type | Package | Signing | Use |
|---|---|---|---|
| `debug` | `in.evorez.browser.debug` | debug key | development; WebView inspection enabled |
| `preview` | `in.evorez.browser.preview` | debug key | release code (R8) for testing size and speed. **Never distribute** |
| `release` | `in.evorez.browser` | your key | distribution |

```sh
./gradlew :app:assembleDebug
./gradlew :app:assemblePreview
./gradlew :app:assembleRelease
```

## Signing a release

Signing is configured only from the environment. Without these variables the
release APK is left unsigned.

| Variable | Meaning |
|---|---|
| `EVO_KEYSTORE_PATH` | path to the keystore file |
| `EVO_KEYSTORE_PASSWORD` | keystore password |
| `EVO_KEY_ALIAS` | key alias |
| `EVO_KEY_PASSWORD` | key password |

Create a key once and back it up somewhere safe. Updates must be signed with the
same key.

```sh
keytool -genkeypair -v -keystore evo-release.jks -alias evo \
  -keyalg RSA -keysize 4096 -validity 10000
```

## Release checklist

1. Increase `versionCode` and `versionName` in `app/build.gradle.kts`.
2. Make sure CI is green, including both emulator jobs.
3. Run the manual checks in [TESTING.md](TESTING.md) with the `preview` APK.
4. Build `release` with the signing variables set.
5. Keep `app/build/outputs/mapping/release/mapping.txt` with the release to read
   crash traces.
