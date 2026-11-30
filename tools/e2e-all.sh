#!/usr/bin/env bash
# Runs the in-game end-to-end test (see SelfTest.java) for every loader / Minecraft version and
# collects report.txt + screenshots into build/e2e/<loader>-<version>/.
#
# Usage: tools/e2e-all.sh [versions] [loaders]     e.g. tools/e2e-all.sh 26.3 neoforge
# Loaders a version does not support ("loaders=" in versions/<v>/gradle.properties) are skipped.
set -u
cd "$(dirname "$0")/.."

versions="${1:-1.21.11,26.1,26.2,26.3}"
loaders="${2:-fabric,neoforge}"
out=build/e2e
mkdir -p "$out"
summary="$out/summary.txt"
: > "$summary"

IFS=',' read -ra VS <<< "$versions"
IFS=',' read -ra LS <<< "$loaders"
for v in "${VS[@]}"; do
  supported=$(sed -n 's/^loaders=//p' "versions/$v/gradle.properties")
  for l in "${LS[@]}"; do
    if [[ -n "$supported" && ",$supported," != *",$l,"* ]]; then
      continue
    fi
    name="$l-$v"
    dest="$out/$name"
    rm -rf "$dest" && mkdir -p "$dest"
    echo "=== $name"
    rm -rf "versions/$v/$l/run-e2e/bk-e2e"
    # Only configure the project under test; retry once for flaky downloads.
    for attempt in 1 2; do
      ./gradlew -Pbk.versions="$v" -Pbk.loaders="$l" ":$name:runE2e" --console=plain > "$dest/gradle.log" 2>&1 && break
      echo "    attempt $attempt failed, see $dest/gradle.log"
    done
    if [[ -f "versions/$v/$l/run-e2e/bk-e2e/report.txt" ]]; then
      cp "versions/$v/$l/run-e2e/bk-e2e/"* "$dest"/
      result=$(grep -a -m1 '^RESULT' "$dest/report.txt")
    else
      result="RESULT: NO REPORT (game did not finish, see $dest/gradle.log)"
    fi
    echo "    $result"
    echo "$name: $result" >> "$summary"
  done
done
echo
cat "$summary"
