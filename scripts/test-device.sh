#!/usr/bin/env bash
# Use only on a fresh, disposable Android emulator.
set -eu
adb wait-for-device
while [[ "$(adb shell getprop sys.boot_completed | tr -d '\r')" != 1 ]]; do sleep 3; done
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
adb shell settings put global animator_duration_scale 0
adb install --no-streaming -r -t android/app/build/outputs/apk/debug/app-debug.apk
adb install --no-streaming -r -t android/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w io.tether.remote.test/androidx.test.runner.AndroidJUnitRunner | tee "$1/results.txt"
for theme in true false; do
  adb exec-out run-as io.tether.remote cat "files/theme-$theme.png" >"$1/theme-$theme.png"
  file "$1/theme-$theme.png" | grep -F 'PNG image'
done
grep -F 'OK (3 tests)' "$1/results.txt"
