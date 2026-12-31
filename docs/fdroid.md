# F-Droid

**English** | [Русский](fdroid.ru.md)

| What | Where |
|---|---|
| The build recipe | `.fdroid.yml` |
| Name, descriptions, what is new, screenshots | `fastlane/metadata/android/<language>/` |
| The encryption, the database and Tor | Gradle builds them from `core`, a submodule; `core/vendor` holds crates of the Tor Project with the changes from `core/patches` |
| `lyrebird` for hidden bridges | `tools/lyrebird.sh` builds it from the sources of the Tor Project, the version and the commit are pinned |
| Built-in bridges | the list is in the sources of the core; the recipe builds with it (`keepBridges`) and asks nobody |
| Screenshots | `tools/screens.sh` takes them again in both languages |

The only prebuilt program in the sources is the Gradle wrapper, `gradle/wrapper/gradle-wrapper.jar`. `core/crates/stickers/src/frames.bin` holds drawings, packed by `core/tools/stickers.mjs` from sources that lie beside it. No analytics, no advertising, no Google services. Dependencies come from Google Maven, Maven Central, the Gradle plugin portal and crates.io, the sources of `lyrebird` from the GitLab of the Tor Project and the Go module proxy.

## Check the recipe

Needs [fdroidserver](https://gitlab.com/fdroid/fdroidserver), Go and a copy of [fdroiddata](https://gitlab.com/fdroid/fdroiddata). From its root:

```sh
cp ../android-client/.fdroid.yml metadata/com.pwnall.pwnger.yml
export ANDROID_HOME=/path/to/sdk
fdroid lint com.pwnall.pwnger
fdroid build --verbose --no-tarball com.pwnall.pwnger
```

The package from the recipe matches file by file the one built by hand, with the NDK named in the recipe and the Go named in `tools/lyrebird.sh`:

```sh
cd ../android-client
(cd core && cargo install --locked "$(grep -o 'cargo-ndk@[0-9.]*' ../.fdroid.yml)")
export ANDROID_NDK_HOME=$ANDROID_HOME/ndk/$(sed -n 's/.*ndk: //p' .fdroid.yml)
tools/lyrebird.sh
./gradlew :app:assembleRelease -PkeepBridges
```

R8 now and then writes one type in `classes.dex` differently; a second build settles it.

## A new version

1. Raise `versionCode` and `versionName` in `app/build.gradle.kts`.
2. Describe what is new in `fastlane/metadata/android/<language>/changelogs/<versionCode>.txt`, 500 characters at most.
3. Raise the versions in `.fdroid.yml` and put the tag `v<versionName>`.
