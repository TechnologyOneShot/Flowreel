#!/usr/bin/env bash
#
# Runs the verification that CANNOT be done without an Android SDK: a clean build, the unit tests, lint,
# an install on a connected device/emulator, a smoke run that opens a bundled video, and screenshots.
# Every PASS/FAIL below is derived from a command's real exit status or real output, and everything this
# script cannot judge is listed as MANUAL at the end rather than being guessed at.
#
# NEVER RUN BY ITS AUTHOR: it was written on a machine with no Android SDK, no Gradle dependency access
# and no device, and only `bash -n` / shellcheck-checked there. Expect to fix a command or two the first time.
#
#   ./scripts/verify_on_device.sh            # needs: JDK 17+, ANDROID_HOME, `adb devices` showing exactly one device
#
set -u
cd "$(dirname "$0")/.." || exit 1
OUT="verification/run-$(date +%Y%m%d-%H%M%S)"
mkdir -p "$OUT/shots"
REPORT="$OUT/REPORT.md"
PKG="com.flowreel.app.debug"          # debug build = applicationIdSuffix ".debug"
APK="app/build/outputs/apk/debug/app-debug.apk"
FAILED=0

say() { printf '%s\n' "$*" | tee -a "$REPORT"; }
step() {                               # step <id> <description> <command...>
  local id="$1" desc="$2"; shift 2
  if "$@" >"$OUT/$id.log" 2>&1; then say "| $id | $desc | PASS |"; else say "| $id | $desc | **FAIL** (see $id.log) |"; FAILED=1; fi
}
shot() { adb exec-out screencap -p >"$OUT/shots/$1.png" 2>>"$OUT/adb.log" && say "|  | screenshot $1.png | captured |" || { say "|  | screenshot $1.png | **FAILED** |"; FAILED=1; }; }

say "# Verification run $(date -u +%FT%TZ)"
say ""; say "Host: $(uname -srm) | JDK: $(java -version 2>&1 | head -1) | adb: $(adb version 2>/dev/null | head -1)"
say ""; say "| Step | What | Result |"; say "|---|---|---|"

# ---- 1-3: build, tests, lint (no device needed) ----
step 01_clean_build   "./gradlew clean assembleDebug"                        ./gradlew clean assembleDebug --stacktrace
step 02_unit_tests    "./gradlew testDebugUnitTest :core:model:test"         ./gradlew testDebugUnitTest :core:model:test --continue --stacktrace
python3 scripts/summarize_junit.py . >"$OUT/unit_test_summary.md" 2>&1; JUNIT_RC=$?
say "|  | unit-test report (scripts/summarize_junit.py) | exit $JUNIT_RC (0 = all passed, 1 = failures, 2 = none ran); see unit_test_summary.md |"
[ "$JUNIT_RC" -ne 0 ] && FAILED=1
step 03_lint          "./gradlew :app:lintDebug"                             ./gradlew :app:lintDebug --stacktrace
step 04_release_r8    "assembleRelease (R8) with placeholders allowed"      ./gradlew :app:assembleRelease -Pflowreel.allowPlaceholderUrls=true --stacktrace

# ---- 5+: needs a device ----
if [ "$(adb devices | awk 'NR>1 && $2=="device"' | wc -l)" -ne 1 ]; then
  say ""; say "**No single connected device/emulator: device steps were NOT run.**"
  say ""; say "Result so far: $([ $FAILED -eq 0 ] && echo 'no failures in the steps that ran' || echo 'FAILURES - see above'). Device steps: NOT RUN."
  exit $FAILED
fi
step 05_room_tests    "Room DAO tests on the device"   ./gradlew :core:database:connectedDebugAndroidTest --stacktrace
bash scripts/device_smoke.sh "$OUT/device" "$APK" "$PKG" >"$OUT/device_smoke.log" 2>&1; DEV_RC=$?
if [ "$DEV_RC" -eq 0 ]; then say "| 06_device_smoke | install, launch, bundled clip, pause/resume, background, crash scan | PASS (see device/REPORT.md: items marked NOT DETERMINED are not passes) |"
else say "| 06_device_smoke | install, launch, bundled clip, pause/resume, background, crash scan | **FAIL** (see device/REPORT.md) |"; FAILED=1; fi

say ""
say "## NOT judged by this script — check by eye in the screenshots / on the device (MANUAL)"
say "- Whether the picture is actually moving and the audio is audible (a screenshot cannot show audio)."
say "- Any step of device/REPORT.md marked NOT DETERMINED: read the matching device/media_session_*.txt by hand."
say "- Seek, fullscreen, Retry after a failed video, background audio (lock the screen), PiP, lock-screen controls."
say "- Online sample videos: open the feed and play one; their URLs have never been verified."
say "- Search, categories, related videos, comments, likes, follow, playlists, downloads."
say "- Contrast, navigation, rotation and large-font behaviour."
exit $FAILED
