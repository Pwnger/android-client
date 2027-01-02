<div align="center">

<img src="docs/img/icon.svg" width="88" alt="">

# Pwnger для Android

**Приватный мессенджер через Tor, на Kotlin и Material 3.**

[![CI](https://github.com/Pwnger/android-client/actions/workflows/ci.yml/badge.svg)](https://github.com/Pwnger/android-client/actions/workflows/ci.yml)
[![Android 10+](https://img.shields.io/badge/Android-10%2B-34a853)](#установка)
[![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack_Compose-7f52ff)](gradle/libs.versions.toml)
[![AGPL-3.0](https://img.shields.io/badge/licence-AGPL--3.0-0e5a52)](LICENSE)

**Русский** | [English](README.md)

[Установка](#установка) · [Как пользоваться](docs/guide.ru.md) · [Сборка](#сборка) · [F-Droid](docs/fdroid.ru.md) · [Ядро](https://github.com/Pwnger/core) · [Политика приватности](https://github.com/Pwnger/core/blob/main/PRIVACY.ru.md)

<img src="fastlane/metadata/android/ru/images/phoneScreenshots/1.jpg" width="160" alt="Чаты"> <img src="fastlane/metadata/android/ru/images/phoneScreenshots/2.jpg" width="160" alt="Что предлагает +"> <img src="fastlane/metadata/android/ru/images/phoneScreenshots/3.jpg" width="160" alt="Переписка"> <img src="fastlane/metadata/android/ru/images/phoneScreenshots/4.jpg" width="160" alt="Список, голосовое сообщение и фото на один просмотр"> <img src="fastlane/metadata/android/ru/images/phoneScreenshots/5.jpg" width="160" alt="Настройки">

</div>

---

> [!IMPORTANT]
> Внешнего аудита безопасности не было. Не полагайтесь на Pwnger там, где ошибка может стоить кому-то безопасности.

## Что это

Телефон сам — служба в сети Tor, и сообщения идут прямо с одного телефона на другой; вместо этого их может принимать почтовый ящик. Без номера, почты, серверов проекта и служб Google. Протокол, шифрование и база лежат в [ядре](https://github.com/Pwnger/core), написанном на Rust. Здесь — интерфейс.

## Установка

В [выпусках](https://github.com/Pwnger/android-client/releases) лежат три пакета для Android 10 и новее:

| Файл | Для чего |
|---|---|
| `pwnger-*-arm64-v8a.apk` | большинство телефонов |
| `pwnger-*-armeabi-v7a.apk` | старые 32-битные телефоны |
| `pwnger-*-universal.apk` | любой телефон, файл больше |

Откройте файл на телефоне и разрешите установку из браузера. Рядом в `SHA256SUMS` лежат контрольные суммы.

## Сборка

Нужны Linux на x86-64, путь без пробелов, JDK 21, Android SDK 37.2 с Build Tools 37.0.0, NDK 30.0.16248370, rustup (он сам поставит нужный Rust), Python 3, CMake и компилятор C.

```sh
git clone --recurse-submodules https://github.com/Pwnger/android-client && cd android-client
(cd core && cargo install cargo-ndk --locked)
tools/lyrebird.sh                         # по желанию: мосты с маскировкой, нужны Go и ANDROID_NDK_HOME
./gradlew :app:installDebug               # на подключённый телефон
./gradlew :app:assembleRelease            # подпишите своим ключом
```

Каждая сборка пробует взять у Tor Project свежий список встроенных мостов, а если не вышло, оставляет прежний; с `-PkeepBridges` список не трогается. С этим ключом, с теми же инструментами и версией cargo-ndk из `.fdroid.yml` чистая копия исходников даёт тот же пакет; изредка R8 записывает один тип иначе, и тогда хватает второй сборки.

### Тесты

```sh
./gradlew :app:testDebugUnitTest :app:lintDebug :app:koverVerifyDebug
```

Тесты открывают настоящие экраны поверх настоящего ядра и переписываются со вторым человеком. Покрыто должно быть не меньше 90 % строк.

Gradle сверяет каждую библиотеку с суммой в `gradle/verification-metadata.xml`. После новой версии:

```sh
./gradlew --write-verification-metadata sha256 :app:assembleRelease :app:assembleDebug :app:lintDebug :app:koverXmlReportDebug
```

### Подписанные выпуски

Метка `v*` запускает [сборку выпуска](.github/workflows/release.yml). Она подписывает пакеты и App Bundle ключом из четырёх секретов репозитория: `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`.

## Безопасность

Об уязвимости сообщите закрыто: [SECURITY.md](https://github.com/Pwnger/core/blob/main/SECURITY.md).

## Лицензия

[GNU AGPL 3.0](LICENSE). Шрифты [Unbounded](https://github.com/w3f/unbounded) и [Onest](https://github.com/simpals/onest) — под SIL OFL 1.1, значки Material Symbols — под Apache 2.0, `lyrebird` из Tor Project — под BSD и частью под GPL 3. Тексты лежат в [licenses](licenses).
