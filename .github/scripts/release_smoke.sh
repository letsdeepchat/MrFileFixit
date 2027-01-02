#!/usr/bin/env bash
# Installs the minified release APK on the running emulator, skips the first-time walkthrough, checks that Back on Home
# asks before closing the app, opens every main tab, Settings and Help, and fails if the
# app crashes or dies. Catches R8 keep-rule problems (serialization routes, PDFBox, ML Kit) that debug tests miss.
set -euo pipefail
apk="$1"
pkg=com.mrfilefixit.app

adb install -r "$apk"
adb logcat -c
adb shell am start -W -n "$pkg/.MainActivity"
sleep 5

# What was on screen instead, so a failure in CI can be explained: focused window, visible ids and texts, install times.
explain() {
  adb shell dumpsys window | grep -E 'mCurrentFocus|mFocusedApp' || true
  adb shell cat /sdcard/ui.xml | grep -oE '(resource-id|text|package)="[^"]+"' | sort | uniq -c | head -n 60 || true
  adb shell dumpsys package "$pkg" | grep -E 'firstInstallTime|lastUpdateTime|versionCode' || true
  adb logcat -d -t 300 '*:W' | grep -iE "$pkg|ANR|not responding|FATAL" | tail -n 40 || true
}

bounds_of() {
  adb shell rm -f /sdcard/ui.xml
  adb shell uiautomator dump /sdcard/ui.xml > /dev/null || true
  adb shell cat /sdcard/ui.xml 2> /dev/null | sed 's/>/>\n/g' | grep "resource-id=\"$1\"" | head -n 1 |
    sed -E 's/.*bounds="\[([0-9]+),([0-9]+)\]\[([0-9]+),([0-9]+)\]".*/\1 \2 \3 \4/' || true
}

# Waits up to about 20 seconds for the item: right after the test suites the emulator can be slow to draw.
tap() {
  bounds=""
  for _ in 1 2 3 4 5 6 7 8; do
    bounds=$(bounds_of "$1")
    if [ -n "$bounds" ]; then break; fi
    sleep 1
  done
  if [ -z "$bounds" ]; then
    echo "::error::Release smoke test: '$1' not found on screen"
    explain
    exit 1
  fi
  read -r x1 y1 x2 y2 <<< "$bounds"
  adb shell input tap $(((x1 + x2) / 2)) $(((y1 + y2) / 2))
  sleep 3
}

# Scrolls the list up, half a screen at a time, until the item is on screen; tap reports it when it never shows.
scroll_to() {
  read -r w h <<< "$(adb shell wm size | tail -n 1 | sed -E 's/.* ([0-9]+)x([0-9]+).*/\1 \2/')"
  for _ in 1 2 3 4; do
    if [ -n "$(bounds_of "$1")" ]; then return; fi
    adb shell input swipe $((w / 2)) $((h * 7 / 10)) $((w / 2)) $((h * 3 / 10)) 600
    sleep 1
  done
}

alive() {
  if ! adb shell pidof "$pkg" > /dev/null; then
    echo "::error::Release build is no longer running after: $1"
    adb logcat -d -b crash || true
    exit 1
  fi
}

alive "launch"
tap walkthrough_skip
alive "walkthrough"
adb shell input keyevent KEYCODE_BACK
sleep 2
tap exit_no
alive "exit question"
for tab in nav_scan nav_image nav_pdf nav_more; do
  tap "$tab"
  alive "$tab"
done
tap nav_home
alive "nav_home"
# Resume and Exam forms are the last cards of the Home grid, below the fold on a phone.
for tool in home_resume home_exam; do
  scroll_to "$tool"
  tap "$tool"
  alive "$tool"
  # The button on screen, not the Back key: after a key press Android focuses the exam search field and opens the
  # keyboard, and the next Back key would only close that.
  tap top_bar_back
done
tap home_settings
alive "settings"
tap settings_help
alive "help"

if adb logcat -d -b crash | grep -q "$pkg"; then
  echo "::error::Release build logged a crash"
  adb logcat -d -b crash
  exit 1
fi
echo "Release build launched and opened every tab without crashing."
