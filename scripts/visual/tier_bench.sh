#!/usr/bin/env bash
# Per-tier frozen screenshot + frame-time samples (developer builds only; emulator numbers are
# functional evidence, not device performance).
#
#   scripts/visual/tier_bench.sh <out-dir> [package] [tiers...]
# Writes <out-dir>/<TIER>.png and <out-dir>/perf.txt (EfAiPerf lines: fps, work p50/p95 in ms).
set -euo pipefail
OUT=${1:?out dir}; PKG=${2:-com.ahmetefe.efai.debug}; shift $(( $# >= 2 ? 2 : 1 ))
TIERS=${*:-ULTRA HIGH MEDIUM LOW}
ADB=${ADB:-adb}; export MSYS_NO_PATHCONV=1
mkdir -p "$OUT"; : > "$OUT/perf.txt"
prop() { "$ADB" shell setprop "log.tag.$1" "$2"; }
prop EfAiPerf DEBUG; prop EfAiFreeze DEBUG
trap 'for x in ULTRA HIGH MEDIUM LOW; do prop EfAiTier$x INFO; done; prop EfAiFreeze INFO; prop EfAiPerf INFO' EXIT
for t in $TIERS; do
  for x in ULTRA HIGH MEDIUM LOW; do prop EfAiTier$x INFO; done
  prop EfAiTier$t DEBUG
  "$ADB" shell am force-stop "$PKG"; sleep 1
  "$ADB" shell am start -n "$PKG/app.efai.MainActivity" >/dev/null
  sleep 4; "$ADB" shell input tap 540 1200; sleep 3; "$ADB" shell input tap 540 1200; sleep 8
  "$ADB" logcat -c; sleep 14
  "$ADB" exec-out screencap -p > "$OUT/$t.png"
  "$ADB" logcat -d -s EfAiPerf:D EfAiScene:W AndroidRuntime:E | grep -E "EfAiPerf|EfAiScene|FATAL|Exception" | tail -6 | sed "s/^/$t: /" >> "$OUT/perf.txt"
  echo "captured $t"
done
cat "$OUT/perf.txt"
