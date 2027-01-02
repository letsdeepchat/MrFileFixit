#!/usr/bin/env bash
# Scripted emulator check of the 1.4.x changes. Never stops on a failed step: every step writes PASS/FAIL/INFO lines
# to results.txt and leaves a screenshot and UI dump, so one run shows everything.
set -uo pipefail
apk="$1"; files="$2"; out="$3"
here="$(cd "$(dirname "$0")" && pwd)"
pkg=com.mrfilefixit.app.debug
main="$pkg/com.mrfilefixit.app.MainActivity"
mkdir -p "$out"; : > "$out/results.txt"
n=0

log() { echo "$*" | tee -a "$out/results.txt"; }
raw_dump() { adb shell rm -f /sdcard/ui.xml; adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1; adb shell cat /sdcard/ui.xml > /tmp/ui.xml 2> /dev/null; }
# A slow emulator shows "<app> isn't responding" for the launcher or System UI; press Wait and read the screen again.
dump() {
  raw_dump
  for _ in 1 2 3; do
    grep -q "isn.t responding" /tmp/ui.xml 2> /dev/null || return 0
    local xy; xy=$(python3 -I "$here/find.py" /tmp/ui.xml text '^Wait$') && adb shell input tap $xy
    echo "  (dismissed a system 'isn't responding' dialog)" >> "$out/results.txt"
    sleep 2; raw_dump
  done
}
shot() {
  n=$((n + 1)); local name; name=$(printf '%03d_%s' "$n" "$1")
  adb exec-out screencap -p > "$out/$name.png" 2> /dev/null; dump; cp /tmp/ui.xml "$out/$name.xml" 2> /dev/null
}
where() { python3 -I "$here/find.py" /tmp/ui.xml "$1" "$2"; }
# find KIND VALUE [TRIES]: waits until the node is on screen, prints its centre.
find_node() {
  local tries="${3:-8}" xy
  for ((i = 0; i < tries; i++)); do
    dump; xy=$(where "$1" "$2") && { echo "$xy"; return 0; }
    sleep 1
  done
  return 1
}
tap() { # tap KIND VALUE [TRIES]
  local xy; xy=$(find_node "$@") || { log "  miss: $1 '$2' not on screen"; return 1; }
  adb shell input tap $xy; sleep 2; return 0
}
# Scrolls down until the node shows, then taps it.
tap_scroll() {
  for _ in 1 2 3 4 5 6; do
    if xy=$(find_node "$1" "$2" 2); then adb shell input tap $xy; sleep 2; return 0; fi
    adb shell input swipe $(X 50) $(Y 75) $(X 50) $(Y 30) 400; sleep 1
  done
  log "  miss: $1 '$2' not found after scrolling"; return 1
}
top() { adb shell dumpsys activity activities | grep -m1 -E 'topResumedActivity|mResumedActivity' | sed -E 's/.*\{[^ ]+ [^ ]+ ([^ ]+).*/\1/'; }
alive() { adb shell pidof "$pkg" > /dev/null; }
# The app's media session states; prints the PLAYING one if any, else the first.
playing() {
  local all; all=$(adb shell dumpsys media_session | awk -v p="$pkg" '/package=/{ours=index($0,p)>0} ours' |
    grep -oE 'state=PlaybackState \{state=[A-Z_]+\([0-9]+\), position=[0-9]+')
  echo "$all" | grep -m1 PLAYING || echo "$all" | head -n1
}
sessions() { adb shell dumpsys media_session | grep -c "package=$pkg" || true; }
crashes() { adb logcat -d -b crash | grep -c "$pkg" || true; }

back_to_more() {
  for _ in 1 2 3; do
    dump; if where id more_player > /dev/null; then return 0; fi
    adb shell input keyevent KEYCODE_BACK; sleep 2
  done
  adb shell am start -n "$main" > /dev/null; sleep 3
  tap id nav_more; dump
  where id more_player > /dev/null || tap_scroll id more_player > /dev/null
}

# Picks Download/<folder>/<file> in the system file picker.
pick() {
  local folder="$1" file="$2"
  sleep 3
  # The picker opens on Recent or the last folder, in grid view with shortened names: match the name's start.
  local start="^${file:0:10}"
  if ! find_node text "$start" 3 > /dev/null; then
    tap desc '^Show roots$' 4 || true
    tap text '^Downloads?$' 4 || true
    tap text "^${folder}$" 4 || true
  fi
  tap_scroll text "$start" && return 0
  # Recent does not list every type: search for the name instead.
  tap desc '^Search$' 3 && { adb shell input text "${file%.*}"; adb shell input keyevent KEYCODE_ENTER; sleep 3; }
  tap_scroll text "$start"
}

read -r W H <<< "$(adb shell wm size | grep -oE '[0-9]+x[0-9]+' | tail -n1 | tr x ' ')"
X() { echo $(($1 * W / 100)); }
Y() { echo $(($1 * H / 100)); }
log "=== Mr File Fixit emulator session  (1.4.1 branch merged: ${MERGED_141:-unknown}, screen ${W}x${H})"
adb shell getprop ro.build.version.release | sed 's/^/Android /' | tee -a "$out/results.txt"
adb shell settings put global hide_error_dialogs 1
adb shell settings put secure immersive_mode_confirmations confirmed
for a in window_animation_scale transition_animation_scale animator_duration_scale; do adb shell settings put global $a 0; done
sleep 30; dump
adb install -r "$apk" > /dev/null && log "PASS install" || log "FAIL install"
adb shell dumpsys package "$pkg" | grep -m2 -E 'versionName|versionCode' | tee -a "$out/results.txt"
adb push "$files/media" /sdcard/Download/ > /dev/null
adb push "$files/docs" /sdcard/Download/ > /dev/null
adb shell content call --method scan_volume --uri content://media --arg external_primary > /dev/null 2>&1
sleep 5
adb logcat -c

# 1. Launch screen (1.4.1 splash logo)
dump
adb shell am start -n "$main" > /dev/null
sleep 0.4; adb exec-out screencap -p > "$out/000_splash_a.png"
sleep 0.6; adb exec-out screencap -p > "$out/000_splash_b.png"
sleep 4
tap id walkthrough_skip 10 && log "PASS walkthrough skipped" || log "INFO no walkthrough"
shot home
alive && log "PASS app running on Home" || log "FAIL app not running after launch"

# 2. More tab shows the new rows
tap id nav_more
shot more_top
if find_node id more_player 3 > /dev/null || { adb shell input swipe $(X 50) $(Y 70) $(X 50) $(Y 40) 300; find_node id more_player 3 > /dev/null; }; then
  log "PASS More shows 'Video & music player' row"
else log "FAIL More has no player row"; fi
find_node id more_viewer 3 > /dev/null && log "PASS More shows 'File viewer' row" || log "FAIL More has no viewer row"
shot more_rows

# 3. Player opened from inside the app, one file at a time
first_video=1
for f in ${MEDIA_SET:-$(ls "$files/media")}; do
  log "--- player: $f"
  adb shell input keyevent KEYCODE_MEDIA_STOP
  back_to_more
  tap id more_player || { log "FAIL $f: player row not tappable"; continue; }
  shot "picker_$f"
  if ! pick media "$f"; then log "FAIL $f: could not pick"; shot "pickfail_$f"; adb shell input keyevent KEYCODE_BACK; continue; fi
  sleep 6
  shot "play_$f"
  t=$(top); s1=$(playing); sleep 3; s2=$(playing)
  log "  top=$t"; log "  media1=$s1"; log "  media2=$s2"; log "  app media sessions: $(sessions)"
  err=$(grep -oE 'text="[^"]*(cannot|can.t|not supported|error|damaged)[^"]*"' /tmp/ui.xml | head -2)
  [ -n "$err" ] && log "  screen says: $err"
  p1=${s1##*position=}; p2=${s2##*position=}
  if [[ "$t" == *Player* ]] && [[ "$s2" == *PLAYING* ]] && [ "${p2:-0}" -gt "${p1:-0}" ] 2> /dev/null; then
    log "PASS $f plays (position ${p1:-?} -> ${p2:-?} ms)"
  elif [[ "$t" == *Player* ]]; then log "FAIL $f: player open but not advancing"
  else log "FAIL $f: player did not open"; fi
  if [ $first_video = 1 ] && [[ "$f" == v* ]]; then
    first_video=0
    adb shell input tap $(X 50) $(Y 45); sleep 1; shot controls_shown
    adb shell input tap $(X 85) $(Y 45); sleep 0.15; adb shell input tap $(X 85) $(Y 45); sleep 1; shot double_tap_forward
    adb shell input swipe $(X 85) $(Y 60) $(X 85) $(Y 35) 500; sleep 1; shot swipe_volume
    adb shell input swipe $(X 15) $(Y 60) $(X 15) $(Y 35) 500; sleep 1; shot swipe_brightness
    adb shell settings put system accelerometer_rotation 0; adb shell settings put system user_rotation 1; sleep 3
    shot landscape; alive && log "PASS survives rotation" || log "FAIL died on rotation"
    adb shell settings put system user_rotation 0; sleep 2
  fi
  if [[ "$f" == a01* ]]; then
    shot audio_screen
    adb shell input keyevent KEYCODE_HOME; sleep 6
    s3=$(playing); log "  after Home: $s3"
    [[ "$s3" == *PLAYING* ]] && log "PASS music keeps playing in the background" || log "FAIL music stopped in the background"
    adb shell cmd statusbar expand-notifications; sleep 2; shot notification_controls
    adb shell cmd statusbar collapse; sleep 1
    adb shell input keyevent KEYCODE_SLEEP; sleep 5; s4=$(playing); adb shell input keyevent KEYCODE_WAKEUP; sleep 2
    adb shell wm dismiss-keyguard 2> /dev/null; adb shell input swipe $(X 50) $(Y 85) $(X 50) $(Y 30) 300; sleep 1
    log "  screen off: $s4"; [[ "$s4" == *PLAYING* ]] && log "PASS plays with screen off" || log "FAIL stopped with screen off"
    adb shell am start -n "$main" > /dev/null; sleep 3
  fi
  alive || log "FAIL app died after $f"
done
adb shell input keyevent KEYCODE_MEDIA_PAUSE

# 4. File viewer from inside the app
for f in ${DOC_SET:-$(ls "$files/docs")}; do
  log "--- viewer: $f"
  back_to_more
  tap id more_viewer || { log "FAIL $f: viewer row not tappable"; continue; }
  if ! pick docs "$f"; then log "FAIL $f: could not pick"; shot "pickfail_$f"; adb shell input keyevent KEYCODE_BACK; continue; fi
  sleep 8
  shot "view_$f"
  t=$(top); log "  top=$t"
  err=$(grep -oE 'text="[^"]*(cannot|can.t|not supported|wrong|damaged|error)[^"]*"' /tmp/ui.xml | head -2)
  [ -n "$err" ] && log "  screen says: $err"
  if [[ "$t" == *Viewer* ]] && [ -z "$err" ]; then log "PASS $f opens in the viewer"
  elif [[ "$f" == *.zip ]] && grep -q 'resource-id="zip' /tmp/ui.xml; then log "PASS $f opens in ZIP tools"
  else log "FAIL $f did not open cleanly"; fi
  if [[ "$f" == d01* ]]; then adb shell input swipe $(X 50) $(Y 70) $(X 50) $(Y 20) 300; sleep 1; shot pdf_scrolled
    tap id viewer_night 2 && shot pdf_night; fi
  alive || log "FAIL app died after $f"
done

# 5. "Open with" from outside the app
if [ -z "${SKIP_DONE:-}" ]; then
log "--- Open with"
adb shell am force-stop "$pkg"
vid=$(adb shell content query --uri content://media/external/video/media --projection _id:_display_name 2> /dev/null | grep v01 | grep -oE '_id=[0-9]+' | cut -d= -f2)
if [ -n "$vid" ]; then
  adb shell am start -a android.intent.action.VIEW -t video/mp4 -d "content://media/external/video/media/$vid" --grant-read-uri-permission > /dev/null 2>&1
  sleep 4; shot openwith_chooser_video
  tap text 'Mr File Fixit' 3 && { tap text '^Just once$' 2 || true; }
  sleep 5; shot openwith_video; t=$(top); log "  top=$t"
  [[ "$t" == *Player* ]] && log "PASS Open with video -> player" || log "FAIL Open with video did not reach the player"
  adb shell input keyevent KEYCODE_BACK; sleep 1; adb shell input keyevent KEYCODE_BACK
fi
did=$(adb shell content query --uri content://media/external/file --projection _id:_display_name 2> /dev/null | grep d01_sample | grep -oE '_id=[0-9]+' | cut -d= -f2)
if [ -n "$did" ]; then
  adb shell am start -a android.intent.action.VIEW -t application/pdf -d "content://media/external/file/$did" --grant-read-uri-permission > /dev/null 2>&1
  sleep 4; shot openwith_chooser_pdf
  tap text 'Mr File Fixit' 3 && { tap text '^Just once$' 2 || true; }
  sleep 5; shot openwith_pdf; t=$(top); log "  top=$t"
  [[ "$t" == *Viewer* ]] && log "PASS Open with PDF -> viewer" || log "FAIL Open with PDF did not reach the viewer"
  adb shell input keyevent KEYCODE_BACK
fi
# Files app: tap a file and choose the app
adb shell am start -a android.intent.action.VIEW -t vnd.android.document/directory \
  -d 'content://com.android.externalstorage.documents/document/primary%3ADownload%2Fmedia' > /dev/null 2>&1
sleep 4; shot files_app
if tap text '^a01_song.mp3$' 5; then sleep 3; shot files_app_chooser
  tap text 'Mr File Fixit' 3 && { tap text '^Just once$' 2 || true; }
  sleep 5; shot files_app_song; t=$(top); log "  top=$t"
  [[ "$t" == *Player* ]] && log "PASS Files app -> Open with -> player" || log "FAIL Files app tap did not reach the player"
fi
adb shell input keyevent KEYCODE_MEDIA_PAUSE

# 5b. ZIP through "Open with" (the picker's Recent view does not list ZIPs)
if [ -n "${ZIP_OPENWITH:-}" ]; then
  log "--- ZIP via Open with"
  zid=$(adb shell content query --uri content://media/external/file --projection _id:_display_name 2> /dev/null | grep d07_archive | grep -oE '_id=[0-9]+' | cut -d= -f2)
  adb shell am start -a android.intent.action.VIEW -t application/zip -d "content://media/external/file/$zid" --grant-read-uri-permission > /dev/null 2>&1
  sleep 4; tap text 'Mr File Fixit' 3 && { tap text '^Just once$' 2 || true; }
  sleep 5; shot zip_openwith
  grep -q 'readme.txt' /tmp/ui.xml && log "PASS ZIP opens and lists its files" || log "FAIL ZIP listing"
  if tap_scroll id zip_extract; then sleep 3; shot zip_folder_picker
    tap text '^Use this folder$' 5 && tap text '^Allow$' 5; sleep 6; shot zip_extracted
    adb shell ls -R /sdcard/Download | grep -E 'readme.txt|sample.pdf|photo.jpg' | tee -a "$out/results.txt"
  fi
  alive && log "PASS app alive after ZIP" || log "FAIL app died in ZIP"
fi

# 6. Settings rows, ZIP, Support preview, Image tab
adb shell am force-stop "$pkg"; adb shell am start -n "$main" > /dev/null; sleep 4
tap id nav_home; tap id home_settings
tap_scroll id settings_default_viewer && { shot default_viewer; log "  top=$(top)"; adb shell input keyevent KEYCODE_BACK; sleep 2; } && log "PASS Settings default viewer row" || log "FAIL default viewer row"
shot settings_after_default
tap_scroll id settings_licences && { shot licences; adb shell input keyevent KEYCODE_BACK; sleep 2; } && log "PASS Settings licences row" || log "FAIL licences row"
adb shell input keyevent KEYCODE_BACK; sleep 2
fi
adb shell am force-stop "$pkg"; adb shell am start -n "$main" > /dev/null; sleep 4
tap id nav_more
tap id more_zip && shot zip_tools && log "PASS ZIP tools opens"
tap text '^Extract$' && tap id upload_drop_zone && pick docs d07_archive && { sleep 4; shot zip_listing
  grep -q 'readme.txt' /tmp/ui.xml && log "PASS ZIP listing shows the archive's files" || log "FAIL ZIP listing"
  tap_scroll id zip_extract && { sleep 3; shot zip_folder_picker
    tap text '^Use this folder$' 5 && tap text '^Allow$' 5; sleep 5; shot zip_extracted
    adb shell ls /sdcard/Download/docs | tee -a "$out/results.txt"; }; }
adb shell input keyevent KEYCODE_BACK; sleep 2
tap id more_zip && tap text '^Create ZIP$' && tap id upload_drop_zone && pick docs d01_sample && { sleep 3; shot zip_create_ready
  tap_scroll id zip_create && { sleep 4; shot zip_create_done; }; }
back_to_more
tap_scroll id more_support && shot support && {
  tap_scroll text 'sponsor' && shot sponsor_preview && log "PASS sponsor preview visible"; }
adb shell input keyevent KEYCODE_BACK; sleep 1; adb shell input keyevent KEYCODE_BACK; sleep 1
tap id nav_image; shot image_tab
if tap_scroll text '^Rotate$' && tap id upload_drop_zone; then
  sleep 3; shot photo_picker
  tap text '^Allow all$' 3 && { sleep 3; shot photo_picker_after_allow; }
  tap desc '^Photo' 5 || tap text 'd06_photo' 3 || true
  tap text '^Add' 3 || tap text '^Done$' 2 || true
  sleep 3; shot rotate_picked
  tap id image_rotate_mirror && { shot rotate_mirror; log "PASS Mirror option present"; }
  tap id image_rotate_flip_vertical && shot rotate_flip
  tap_scroll id image_run && { sleep 6; shot rotate_result; }
  alive && log "PASS Rotate with Mirror ran" || log "FAIL app died in Rotate"
else log "FAIL could not open Rotate with a photo"; fi

log "--- crash buffer lines for the app: $(crashes)"
adb logcat -d -b crash > "$out/crash.txt"
adb logcat -d > "$out/logcat.txt"
adb logcat -d | grep -iE "exoplayer|media3|PlaybackService|PlayerActivity|ffmpeg|MediaCodec.*error|AudioTrack.*error" | tail -n 150 > "$out/player_log.txt"
log "=== done"
