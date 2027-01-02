<div align="center">

<img src="docs/img/icon.svg" width="88" alt="">

# Pwnger for Android

**A private messenger over Tor, in Kotlin and Material 3.**

[![CI](https://github.com/Pwnger/android-client/actions/workflows/ci.yml/badge.svg)](https://github.com/Pwnger/android-client/actions/workflows/ci.yml)
[![Android 10+](https://img.shields.io/badge/Android-10%2B-34a853)](#install)
[![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack_Compose-7f52ff)](gradle/libs.versions.toml)
[![AGPL-3.0](https://img.shields.io/badge/licence-AGPL--3.0-0e5a52)](LICENSE)

**English** | [Русский](README.ru.md)

[Install](#install) · [Guide](docs/guide.md) · [Build](#build) · [F-Droid](docs/fdroid.md) · [Core](https://github.com/Pwnger/core) · [Privacy policy](https://github.com/Pwnger/core/blob/main/PRIVACY.md)

<img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.jpg" width="160" alt="Chats"> <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.jpg" width="160" alt="What + offers"> <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3.jpg" width="160" alt="A conversation"> <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/4.jpg" width="160" alt="A list, a voice message and a photo to be seen once"> <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/5.jpg" width="160" alt="Settings">

</div>

---

> [!IMPORTANT]
> There has been no external security audit. Do not rely on Pwnger where a mistake can cost somebody their safety.

## What it is

The phone itself is a service in the Tor network, and messages go straight from one phone to the other; a mailbox can take them in instead. No phone number, no email, no servers of the project, no Google services. The protocol, the encryption and the database are in the [core](https://github.com/Pwnger/core), written in Rust. This repository holds the interface.

## Install

The [releases](https://github.com/Pwnger/android-client/releases) hold three packages for Android 10 and newer:

| File | For |
|---|---|
| `pwnger-*-arm64-v8a.apk` | most phones |
| `pwnger-*-armeabi-v7a.apk` | old 32-bit phones |
| `pwnger-*-universal.apk` | any phone, a bigger file |

Open the file on the phone and allow installing from the browser. `SHA256SUMS` next to the files holds their sums.

## Build

Needs Linux on x86-64, a path without spaces, JDK 21, Android SDK 37.2 with Build Tools 37.0.0, NDK 30.0.16248370, rustup (it installs the right Rust by itself), Python 3, CMake and a C compiler.

```sh
git clone --recurse-submodules https://github.com/Pwnger/android-client && cd android-client
(cd core && cargo install cargo-ndk --locked)
tools/lyrebird.sh                         # optional: hidden bridges, needs Go and ANDROID_NDK_HOME
./gradlew :app:installDebug               # onto the connected phone
./gradlew :app:assembleRelease            # sign it with your own key
```

Every build tries to take a fresh list of built-in bridges from the Tor Project and keeps the former one if that fails; with `-PkeepBridges` the list is not touched. With that option, the same tools and the version of cargo-ndk from `.fdroid.yml` a clean checkout gives the same package; R8 now and then writes one type differently, and a second build settles it.

### Tests

```sh
./gradlew :app:testDebugUnitTest :app:lintDebug :app:koverVerifyDebug
```

The tests open real screens on top of the real core and exchange messages with a second person. At least 90 % of the lines have to be covered.

Gradle compares every library with the sum in `gradle/verification-metadata.xml`. After a new version:

```sh
./gradlew --write-verification-metadata sha256 :app:assembleRelease :app:assembleDebug :app:lintDebug :app:koverXmlReportDebug
```

### Signed releases

A tag `v*` starts the [release workflow](.github/workflows/release.yml). It signs the packages and an App Bundle with the key from four secrets of the repository: `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`.

## Security

Report a vulnerability in private: [SECURITY.md](https://github.com/Pwnger/core/blob/main/SECURITY.md).

## Licence

[GNU AGPL 3.0](LICENSE). The fonts [Unbounded](https://github.com/w3f/unbounded) and [Onest](https://github.com/simpals/onest) are under SIL OFL 1.1, the Material Symbols icons are under Apache 2.0, `lyrebird` of the Tor Project is under BSD and partly GPL 3. The texts are in [licenses](licenses).
