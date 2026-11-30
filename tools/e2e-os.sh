#!/usr/bin/env bash
# End-to-end test with real OS input (macOS): starts the game in "os" self-test mode and lets
# tools/os_input.swift post keyboard / wheel / mouse events to the game process.
# Results go to build/e2e/os-<loader>-<version>/.
#
# Usage: tools/e2e-os.sh [version] [loader]      e.g. tools/e2e-os.sh 26.3 fabric
set -u
cd "$(dirname "$0")/.."
v="${1:-26.3}"
l="${2:-fabric}"
name="$l-$v"
run="versions/$v/$l/run-e2e/bk-e2e"
dest="build/e2e/os-$name"
rm -rf "$run" "$dest" && mkdir -p "$dest" "$run"

./gradlew -Pbk.versions="$v" -Pbk.loaders="$l" ":$name:runE2eOs" --console=plain > "$dest/gradle.log" 2>&1 &
game=$!
swift tools/os_input.swift "$run" | tee "$dest/driver.log"
wait "$game"

if [[ -f "$run/report-os.txt" ]]; then
  cp "$run"/* "$dest"/
  grep -m1 '^RESULT' "$dest/report-os.txt"
else
  echo "RESULT: NO REPORT (see $dest/gradle.log)"
fi
