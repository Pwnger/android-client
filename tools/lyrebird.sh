#!/bin/sh
# Builds lyrebird of the Tor project: the program that disguises bridges (obfs4, webtunnel, snowflake, meek).
# Needs Go and ANDROID_NDK_HOME. The app works without it, but cannot use such bridges.
set -e
VERSION=0.10.2 # newest: https://gitlab.torproject.org/tpo/anti-censorship/pluggable-transports/lyrebird.git
COMMIT=0b5d00a0abb2ba558b242713be19a96b377a64fd
# The same compiler everywhere: `go` fetches it itself and checks its sum.
GO=1.27.5 # newest: https://go.googlesource.com/go
export GOTOOLCHAIN=go$GO
cd "$(dirname "$0")/.."
out=$PWD/app/src/main/jniLibs
src=$(mktemp -d)
trap 'rm -rf "$src" "$out.new"' EXIT
git clone -q --depth 1 -b "$VERSION" -c advice.detachedHead=false \
    https://gitlab.torproject.org/tpo/anti-censorship/pluggable-transports/lyrebird.git "$src"
cd "$src"
[ "$(git rev-parse HEAD)" = "$COMMIT" ] || { echo "the tag $VERSION points to other code" >&2; exit 1; }
for pair in arm64:aarch64-linux-android:arm64-v8a arm:armv7a-linux-androideabi:armeabi-v7a amd64:x86_64-linux-android:x86_64; do
    IFS=: read -r arch system abi <<EOF
$pair
EOF
    # cgo is needed to resolve host names: Android has no resolv.conf of its own. checklinkname=0 is asked for by the
    # anet library: since Android 11 the usual list of network addresses is closed to apps, and it works around this inside net.
    # No buildid: it was the only thing in which the same program from two computers differed.
    CC=$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin/${system}29-clang \
        CGO_ENABLED=1 GOOS=android GOARCH=$arch go build -trimpath -buildvcs=false \
        -ldflags="-s -w -buildid= -checklinkname=0 -X main.lyrebirdVersion=$VERSION -extldflags=-Wl,-z,max-page-size=16384" \
        -o "$out.new/$abi/liblyrebird.so" ./cmd/lyrebird
done
# All at once: a build cut short must not leave different ones for different phones.
rm -rf "$out"
mv "$out.new" "$out"
ls -l "$out"/*/liblyrebird.so
