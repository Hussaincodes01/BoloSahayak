#!/usr/bin/env bash
# Runs on the CI emulator: device tests, then installs the release APK, launches it, drives it with the
# monkey (random taps), takes screenshots and fails if the app crashed or froze.
set -u
mkdir -p emu
exec > >(tee -a emu/run.txt) 2>&1
./gradlew --no-daemon :app:connectedDebugAndroidTest > emu/instrumented.txt 2>&1; echo "instrumented exit $?" >> emu/instrumented.txt
cp -r app/build/reports/androidTests emu/ 2>/dev/null || true
adb uninstall com.bolosahayak.app >/dev/null 2>&1 || true
adb install -r out/BoloSahayak-v2.apk > emu/install.txt 2>&1 || { cat emu/install.txt; exit 1; }
adb logcat -c
adb shell am start -W -n com.bolosahayak.app/.MainActivity > emu/start.txt 2>&1
sleep 10
adb exec-out screencap -p > emu/01-launch.png
adb shell input tap 540 1900; sleep 3
adb exec-out screencap -p > emu/02-tap.png
adb shell monkey -p com.bolosahayak.app --throttle 300 --pct-syskeys 0 --pct-appswitch 0 -s 42 -v 800 > emu/monkey.txt 2>&1
sleep 2
adb exec-out screencap -p > emu/03-after-monkey.png
adb logcat -d > emu/logcat.txt
grep -nE "FATAL EXCEPTION|ANR in com.bolosahayak|has died" emu/logcat.txt > emu/crashes.txt
if [ -s emu/crashes.txt ]; then echo "CRASHES:"; cat emu/crashes.txt; grep -n -A30 "FATAL EXCEPTION" emu/logcat.txt | head -80; exit 1; fi
grep -q "Monkey finished" emu/monkey.txt || { echo "monkey did not finish"; tail -40 emu/monkey.txt; exit 1; }
grep -q "instrumented exit 0" emu/instrumented.txt || { echo "device tests failed"; tail -60 emu/instrumented.txt; exit 1; }
echo "Emulator smoke test passed"
