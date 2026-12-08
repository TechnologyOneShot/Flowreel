#!/usr/bin/env bash
#
# The on-device part of the verification, shared by scripts/verify_on_device.sh and the CI "emulator-smoke" job:
# install the debug APK, launch it, open the first BUNDLED clip through its deep link (it needs no network),
# check what the media session reports (playing, paused, playing, still playing after Home), take screenshots,
# and scan logcat for crashes.
#
# What a PASS means here — and does not: it comes from a command's real exit status or real output. "Playing"
# is read from `dumpsys media_session` (state 3); if that cannot be read the result is "NOT DETERMINED", never
# a pass. A screenshot cannot show sound, and nothing here checks seek, fullscreen, Retry, or any online video.
#
# NEVER RUN BY ITS AUTHOR on a device. Only its control flow and its parsing were exercised, against a fake `adb`.
#
#   scripts/device_smoke.sh <out-dir> <apk> <package>
#
set -u
OUT="${1:?usage: device_smoke.sh <out-dir> <apk> <package>}"; APK="${2:?apk}"; PKG="${3:?package}"
mkdir -p "$OUT/shots"
REPORT="$OUT/REPORT.md"
FAILED=0
nap() { sleep "$(awk -v s="$1" -v k="${SMOKE_SLEEP_SCALE:-1}" 'BEGIN{print s*k}')"; }
say() { printf '%s\n' "$*" | tee -a "$REPORT"; }
shot() { if adb exec-out screencap -p >"$OUT/shots/$1.png" 2>>"$OUT/adb.log"; then say "|  | screenshot $1.png | captured |"; else say "|  | screenshot $1.png | **FAILED** |"; FAILED=1; fi; }
dump() { adb shell dumpsys media_session >"$OUT/$1.txt" 2>&1; }
# Prints the PlaybackState code (3 = PLAYING, 2 = PAUSED) of THIS app's media session, or nothing if it is not found.
state_of() { awk -v pkg="package=$PKG" '$0 ~ pkg {f=1} f && /state=PlaybackState/ {match($0, /state=[0-9]+/); print substr($0, RSTART+6, RLENGTH-6); exit}' "$1"; }
expect_state() {   # expect_state <label> <dump-file> <expected-code> <expected-name>
  local got; got="$(state_of "$OUT/$2.txt")"
  if [ -z "$got" ]; then say "| $1 | media_session state of $PKG | NOT DETERMINED (no session found in $2.txt: read it by hand) |"
  elif [ "$got" = "$3" ]; then say "| $1 | media_session state of $PKG | PASS ($4 = $got) |"
  else say "| $1 | media_session state of $PKG | **FAIL** (expected $4 = $3, saw $got) |"; FAILED=1; fi
}

say "| Step | What | Result |"; say "|---|---|---|"
if adb install -r "$APK" >"$OUT/install.log" 2>&1; then say "| install | adb install -r | PASS |"; else say "| install | adb install -r | **FAIL** (see install.log) |"; FAILED=1; exit 1; fi
adb shell pm clear "$PKG" >/dev/null 2>&1
adb shell pm grant "$PKG" android.permission.POST_NOTIFICATIONS >/dev/null 2>&1   # no-op below Android 13
adb logcat -c
adb shell monkey -p "$PKG" -c android.intent.category.LAUNCHER 1 >"$OUT/launch.log" 2>&1
nap 8; shot 01_home

# The first bundled clip. 15 s long, so everything that needs it PLAYING happens in the first ~10 s.
adb shell am start -a android.intent.action.VIEW -d "flowreel://video/local-1" "$PKG" >"$OUT/deeplink.log" 2>&1
nap 6; shot 02_watch_bundled; dump media_session_1_playing
expect_state "playing"  media_session_1_playing 3 PLAYING
adb shell input keyevent KEYCODE_MEDIA_PAUSE; nap 2; shot 03_after_pause; dump media_session_2_paused
expect_state "pause"    media_session_2_paused 2 PAUSED
adb shell input keyevent KEYCODE_MEDIA_PLAY;  nap 1; dump media_session_3_resumed
expect_state "resume"   media_session_3_resumed 3 PLAYING
adb shell input keyevent KEYCODE_HOME;        nap 2; shot 04_home_while_backgrounded; dump media_session_4_background
expect_state "background playback" media_session_4_background 3 PLAYING
adb shell cmd statusbar expand-notifications >/dev/null 2>&1; nap 1; shot 05_notification_shade
adb shell cmd statusbar collapse >/dev/null 2>&1

adb logcat -d >"$OUT/logcat_full.txt" 2>&1
grep -E "FATAL EXCEPTION|AndroidRuntime" "$OUT/logcat_full.txt" >"$OUT/crashes.txt"
if [ -s "$OUT/crashes.txt" ]; then say "| no crash | no FATAL EXCEPTION in logcat | **FAIL** (see crashes.txt) |"; FAILED=1; else say "| no crash | no FATAL EXCEPTION in logcat | PASS |"; fi
grep "PlaybackManager" "$OUT/logcat_full.txt" >"$OUT/playback_manager_log.txt"
say "|  | PlaybackManager log lines (a playback error is logged here with its Media3 code) | $(wc -l <"$OUT/playback_manager_log.txt") lines |"
exit "$FAILED"
