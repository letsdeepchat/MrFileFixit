#!/usr/bin/env bash
source "$(dirname "$0")/lib.sh"
start_app
tour() {
  home; shot "home_$1"; adb shell input swipe $(X 50) $(Y 75) $(X 50) $(Y 25) 400; sleep 1; shot "home_grid_$1"
  for t in resume exam zip viewer; do where id "home_$t" > /dev/null && log "PASS home_$t visible"; done
  tap id nav_more; shot "more_$1"; adb shell input swipe $(X 50) $(Y 75) $(X 50) $(Y 25) 400; sleep 1; shot "more_end_$1"
  tap id nav_image; shot "image_$1"; tap id nav_pdf; shot "pdf_$1"
  home; tap id home_files; shot "files_$1"; home
}
# Libraries: cold open, recorded, to see whether "Open settings" flashes.
flash() {
  adb shell am force-stop "$pkg"; adb shell am start -n "$main" > /dev/null; sleep 5
  adb shell "screenrecord --time-limit 6 --size 540x1200 /sdcard/$1.mp4" & sleep 1.5
  tap id "home_$1" 2; wait; adb pull "/sdcard/$1.mp4" "$out/$1.mp4" > /dev/null
  ffmpeg -v error -y -i "$out/$1.mp4" -vf "fps=12,scale=180:-1,tile=12x5" -frames:v 1 "$out/flash_$1.png"; shot "library_$1"
}
home; tap id home_scan; dump; where id nav_scan > /dev/null && log "INFO scan opened"; adb shell input keyevent KEYCODE_BACK; sleep 1; dump
where id home > /dev/null && log "PASS Back from Scan returns Home" || log "FAIL Back from Scan"
tap id home_pdf; adb shell input keyevent KEYCODE_BACK; sleep 1; dump; where id home > /dev/null && log "PASS Back from PDF returns Home" || log "FAIL Back from PDF"
tour light; flash music; flash video
tap id nav_more 3; home; tap id nav_more; tap text '^Dark$'; sleep 2
tour dark
home; tap id home_image; adb shell input swipe $(X 50) $(Y 75) $(X 50) $(Y 25) 400; sleep 1; shot image_tools_dark
# Phone held sideways with something loaded: the rail layout and the bar
open_ext a02_tone.mp3 audio/mpeg; adb shell input keyevent KEYCODE_BACK; home; shot mini_dark
adb shell settings put system accelerometer_rotation 0; adb shell settings put system user_rotation 1; sleep 3; shot mini_landscape
log "crashes: $(crashes)"; adb logcat -d -b crash > "$out/crash.txt"
