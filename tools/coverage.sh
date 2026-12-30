#!/bin/sh
# Coverage of the Rust bridge by the screen tests: at least 90 % of lines. koverVerifyDebug checks Kotlin.
# Needs python3 and `rustup component add llvm-tools` in core/.
set -e
cd "$(dirname "$0")/.."
root=$PWD
dir=${CARGO_TARGET_DIR:-$root/target}-cov
mkdir -p "$dir/raw"
dir=$(cd "$dir" && pwd)
rm -f "$dir"/raw/*
# The core is tested in its own repository, here only its bridge is measured. Counters are written straight to the file (%c):
# Gradle sometimes kills the test process before it could write them on exit.
printf '#!/bin/sh\nexec "$@" -C instrument-coverage -C llvm-args=-runtime-counter-relocation\n' > "$dir/wrap.sh"
chmod +x "$dir/wrap.sh"
CARGO_TARGET_DIR=$dir RUSTC_WORKSPACE_WRAPPER=$dir/wrap.sh LLVM_PROFILE_FILE=$dir/raw/%p-%m%c.profraw \
    ./gradlew --no-configuration-cache :app:rustHere --rerun :app:testDebugUnitTest --rerun
bin=$(dirname "$(find "$(cd core && rustc --print sysroot)" -name llvm-cov | head -1)")
"$bin/llvm-profdata" merge -sparse "$dir"/raw/*.profraw -o "$dir/all.profdata"
"$bin/llvm-cov" export "$dir/debug/libmsgr.so" -instr-profile="$dir/all.profdata" -summary-only "$root/core/crates/bridge/src" | python3 -c '
import json, sys
part = json.load(sys.stdin)["data"][0]["totals"]["lines"]["percent"]
print(f"bridge: {part:.1f} % of lines")
sys.exit(part < 90)'
