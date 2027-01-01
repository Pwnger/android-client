# F-Droid

**Русский** | [English](fdroid.md)

| Что | Где |
|---|---|
| Рецепт сборки | `.fdroid.yml` |
| Имя, описания, что нового, снимки экрана | `fastlane/metadata/android/<language>/` |
| Шифрование, база и Tor | Gradle собирает их из подмодуля `core`; в `core/vendor` лежат крейты проекта Tor с правками из `core/patches` |
| `lyrebird` для мостов с маскировкой | `tools/lyrebird.sh` собирает его из исходников Tor Project, версия и коммит закреплены |
| Встроенные мосты | список лежит в исходниках ядра; рецепт собирает с ним (`keepBridges`) и никого не спрашивает |
| Снимки экрана | `tools/screens.sh` снимает их заново на обоих языках |

Единственная готовая программа в исходниках — обёртка Gradle, `gradle/wrapper/gradle-wrapper.jar`. В `core/crates/stickers/src/frames.bin` лежат рисунки, упакованные `core/tools/stickers.mjs` из исходников рядом. Аналитики, рекламы и служб Google нет. Зависимости берутся из Google Maven, Maven Central, каталога плагинов Gradle и crates.io, исходники `lyrebird` — из GitLab проекта Tor и прокси модулей Go.

## Проверить рецепт

Нужны [fdroidserver](https://gitlab.com/fdroid/fdroidserver), Go и копия [fdroiddata](https://gitlab.com/fdroid/fdroiddata). Из её корня:

```sh
cp ../android-client/.fdroid.yml metadata/com.pwnall.pwnger.yml
export ANDROID_HOME=/path/to/sdk
fdroid lint com.pwnall.pwnger
fdroid build --verbose --no-tarball com.pwnall.pwnger
```

Пакет по рецепту файл в файл совпадает с тем, что собран вручную, с NDK из рецепта и Go из `tools/lyrebird.sh`:

```sh
cd ../android-client
(cd core && cargo install --locked "$(grep -o 'cargo-ndk@[0-9.]*' ../.fdroid.yml)")
export ANDROID_NDK_HOME=$ANDROID_HOME/ndk/$(sed -n 's/.*ndk: //p' .fdroid.yml)
tools/lyrebird.sh
./gradlew :app:assembleRelease -PkeepBridges
```

Изредка R8 иначе записывает один тип в `classes.dex`; тогда помогает повторная сборка.

## Новая версия

1. Поднимите `versionCode` и `versionName` в `app/build.gradle.kts`.
2. Опишите новое в `fastlane/metadata/android/<language>/changelogs/<versionCode>.txt`, не больше 500 знаков.
3. Поднимите версии в `.fdroid.yml` и поставьте метку `v<versionName>`.
