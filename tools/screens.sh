#!/bin/sh
# Renews the pictures of README and of the F-Droid page from real screens: tools/screens.sh. Needs ImageMagick.
set -e
cd "$(dirname "$0")/.."
./gradlew :app:testDebugUnitTest -Pshots
for shot in app/shots/shop/*/*.png; do
    to=fastlane/metadata/android/$(basename "$(dirname "$shot")")/images/phoneScreenshots
    mkdir -p "$to"
    convert "$shot" -resize 1080x -strip -quality 88 "$to/$(basename "$shot" .png).jpg"
done
