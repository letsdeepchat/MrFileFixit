#!/usr/bin/env bash
source "$(dirname "$0")/lib.sh"
start_app
home; tap id nav_pdf; home; adb shell input swipe $(X 50) $(Y 75) $(X 50) $(Y 25) 400; tap id home_exam 3; home
open_ext a02_tone.mp3 audio/mpeg; adb shell input keyevent KEYCODE_BACK; sleep 1; home; raw mini
adb shell settings put system accelerometer_rotation 0
for r in 1 0 1; do adb shell settings put system user_rotation $r; sleep 3; raw "rotation_$r"; done
tap id nav_pdf; shot pdf_landscape; adb shell settings put system user_rotation 0; sleep 3; shot pdf_portrait
open_ext v10_plain.mp4 video/mp4; adb shell settings put system user_rotation 1; sleep 3; raw video_landscape; check "video plays on after rotation" playing
log "crashes: $(crashes)"; adb logcat -d -b crash > "$out/crash.txt"
