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
| `preview` | `in.evorez.browser.preview` | preview test key (`gradle/evo-preview.p12`) | release code (R8) for testing; published only as a marked test pre-release; each build installs over the last |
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

## Publishing a release

Pushing a version tag runs [the release workflow](../.github/workflows/release.yml).
It builds the APK, installs and tries that exact file on an emulator, and only
then publishes it on the Releases page with its checksum and R8 mapping.

| Tag | Signing secrets | Published |
|---|---|---|
| `v0.1.0` | set | the signed `release` APK, as a release |
| `v0.1.0-beta.1` | set | the signed `release` APK, as a pre-release |
| `v0.1.0-preview.1` | not set | the `preview` APK, as a marked test pre-release |

Any other combination fails without publishing. The tag must match `versionName`.

### One-time signing setup

Create the key with the `keytool` command above (it asks for one password, used
for both the keystore and the key). In the repository's **Settings › Secrets and
variables › Actions**, add:

| Secret | Value |
|---|---|
| `EVO_KEYSTORE_BASE64` | output of `base64 -w0 evo-release.jks` (macOS: `base64 -i evo-release.jks`) |
| `EVO_KEYSTORE_PASSWORD` | the password |
| `EVO_KEY_ALIAS` | `evo` |
| `EVO_KEY_PASSWORD` | the password |

Keep a copy of the keystore file and password somewhere safe and private. Without
them, no update can be installed over the app, and GitHub cannot give a secret
back. Google plans to require developer verification for apps installed from
outside its stores during 2027; register `in.evorez.browser` and this key then.

### Checklist

1. Increase `versionCode` and `versionName` in `app/build.gradle.kts`.
2. Update [RELEASE_NOTES.md](RELEASE_NOTES.md).
3. Make sure CI is green, including both emulator jobs.
4. Run the manual checks in [TESTING.md](TESTING.md) with the `preview` APK.
5. Push the tag.
