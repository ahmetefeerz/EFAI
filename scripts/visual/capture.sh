#!/usr/bin/env bash
# Deterministic home-scene frames for visual regression (developer builds only).
#
# Freezes scene time, disk phase and orbit drift (log.tag.EfAiFreeze, honoured only together with
# log.tag.EfAiPerf) and pins each quality tier in turn, so two builds render the same frame.
# Needs: adb on PATH or $ADB, one device/emulator, English locale, onboarding already done.
#
#   scripts/visual/capture.sh <out-dir> [package] [tiers...]
#   e.g. scripts/visual/capture.sh build/visual/new com.ahmetefe.efai.debug ULTRA HIGH MEDIUM LOW
set -euo pipefail
OUT=${1:?out dir}; PKG=${2:-com.ahmetefe.efai.debug}; shift $(( $# >= 2 ? 2 : 1 ))
TIERS=${*:-ULTRA HIGH MEDIUM LOW}
ADB=${ADB:-adb}; export MSYS_NO_PATHCONV=1
mkdir -p "$OUT"
prop() { "$ADB" shell setprop "log.tag.$1" "$2"; }
prop EfAiPerf DEBUG; prop EfAiFreeze DEBUG
trap 'for x in ULTRA HIGH MEDIUM LOW; do prop EfAiTier$x INFO; done; prop EfAiFreeze INFO; prop EfAiPerf INFO' EXIT
for t in $TIERS; do
  for x in ULTRA HIGH MEDIUM LOW; do prop EfAiTier$x INFO; done
  prop EfAiTier$t DEBUG
  "$ADB" shell am force-stop "$PKG"; sleep 1
  "$ADB" shell am start -n "$PKG/app.efai.MainActivity" >/dev/null
  # Two taps skip the launch cinematic whatever phase it is in; then let the frozen frame settle.
  sleep 4; "$ADB" shell input tap 540 1200; sleep 3; "$ADB" shell input tap 540 1200; sleep 9
  "$ADB" exec-out screencap -p > "$OUT/$t.png"
  echo "captured $OUT/$t.png"
done
