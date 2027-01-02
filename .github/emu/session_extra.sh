#!/usr/bin/env bash
# Temporary scripted emulator regression check (Home, sponsor preview, players, File Manager, "Open with").
# Never stops on a failed step.
set -uo pipefail
apk="$1"; files="$2"; out="$3"
here="$(cd "$(dirname "$0")" && pwd)"
pkg=com.mrfilefixit.app.debug
main="$pkg/com.mrfilefixit.app.MainActivity"
mkdir -p "$out"; : > "$out/results.txt"
n=0
log() { echo "$*" | tee -a "$out/results.txt"; }
raw_dump() { adb shell rm -f /sdcard/ui.xml; adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1; adb shell cat /sdcard/ui.xml > /tmp/ui.xml 2> /dev/null; }
dump() {
  raw_dump
  for _ in 1 2 3; do
    grep -q "isn.t responding" /tmp/ui.xml 2> /dev/null || return 0
    local xy; xy=$(python3 -I "$here/find.py" /tmp/ui.xml text '^Wait$') && adb shell input tap $xy
    sleep 2; raw_dump
  done
}
shot() { n=$((n + 1)); local name; name=$(printf '%03d_%s' "$n" "$1"); adb exec-out screencap -p > "$out/$name.png" 2> /dev/null; dump; cp /tmp/ui.xml "$out/$name.xml" 2> /dev/null; }
where() { python3 -I "$here/find.py" /tmp/ui.xml "$1" "$2" ${4:-}; }
find_node() { local tries="${3:-8}" xy; for ((i = 0; i < tries; i++)); do dump; xy=$(where "$1" "$2" "" ${4:-}) && { echo "$xy"; return 0; }; sleep 1; done; return 1; }
tap() { local xy; xy=$(find_node "$@") || { log "  miss: $1 '$2' not on screen"; return 1; }; adb shell input tap $xy; sleep 2; return 0; }
tap_scroll() {
  for _ in 1 2 3 4 5 6; do
    if xy=$(find_node "$1" "$2" 2); then adb shell input tap $xy; sleep 2; return 0; fi
    adb shell input swipe $(X 50) $(Y 75) $(X 50) $(Y 30) 400; sleep 1
  done
  log "  miss: $1 '$2' not found after scrolling"; return 1
}
# Position (ms) and speed of the app's media session.
state() { adb shell dumpsys media_session | awk -v p="$pkg" '/package=/{ours=index($0,p)>0} ours' | grep -m1 -oE 'state=PlaybackState \{state=[A-Z_]+\([0-9]+\), position=[0-9]+, buffered position=[0-9]+, speed=[0-9.]+'; }
pos() { state | grep -oE 'position=[0-9]+' | head -n1 | cut -d= -f2; }
speed() { state | grep -oE 'speed=[0-9.]+' | cut -d= -f2; }
crashes() { adb logcat -d -b crash | grep -c "$pkg" || true; }
pick() {
  local folder="$1" file="$2"; sleep 3
  local start="^${file:0:10}"
  if ! find_node text "$start" 3 > /dev/null; then
    tap desc '^Show roots$' 4 || true; tap text '^Downloads?$' 4 || true; tap text "^${folder}$" 4 || true
  fi
  tap_scroll text "$start" && return 0
  tap desc '^Search$' 3 && { adb shell input text "${file%.*}"; adb shell input keyevent KEYCODE_ENTER; sleep 3; }
  tap_scroll text "$start"
}
to_more() {
  adb shell am start -n "$main" > /dev/null; sleep 3
  for _ in 1 2 3 4; do dump; where id nav_more > /dev/null && break; adb shell input keyevent KEYCODE_BACK; sleep 1; done
  tap id nav_more
}
read -r W H <<< "$(adb shell wm size | grep -oE '[0-9]+x[0-9]+' | tail -n1 | tr x ' ')"
X() { echo $(($1 * W / 100)); }
Y() { echo $(($1 * H / 100)); }
log "=== emulator session, screen ${W}x${H}"
adb shell settings put global hide_error_dialogs 1
adb shell settings put secure immersive_mode_confirmations confirmed
for a in window_animation_scale transition_animation_scale animator_duration_scale; do adb shell settings put global $a 1; done
sleep 20
adb install -r "$apk" > /dev/null && log "PASS install" || log "FAIL install"
adb push "$files/media" /sdcard/Download/ > /dev/null
adb shell content call --method scan_volume --uri content://media --arg external_primary > /dev/null 2>&1
sleep 5; adb logcat -c

long_press() { local xy; xy=$(find_node "$@") || { log "  miss: $1 '$2' not on screen"; return 1; }; adb shell input swipe $xy $xy 900; sleep 2; }
# Player controls hide after a few seconds; bring them back before tapping one.
controls() { dump; where desc '^More options$' > /dev/null || { adb shell input tap $(X 50) $(Y 45); sleep 1; }; }
media_id() { adb shell content query --uri content://media/external/file --projection _id --where "_display_name=\'$1\'" | grep -oE '_id=[0-9]+' | head -n1 | cut -d= -f2; }
open_ext() {
  local file="$1" mime="$2" id; id=$(media_id "$file")
  [ -z "$id" ] && { log "FAIL open with $file: not in MediaStore"; return 1; }
  adb shell am start -a android.intent.action.VIEW -d "content://media/external/file/$id" -t "$mime" -p "$pkg" \
    --grant-read-uri-permission > /dev/null 2>&1
  sleep 5
}
has() { grep -qE "$1" /tmp/ui.xml; }

adb shell am start -n "$main" > /dev/null; sleep 5; tap id walkthrough_skip 6 || true
playing() { state | grep -q 'PLAYING'; }
menu() { controls; tap desc '^More options$' 3; }

# A. Equalizer on music
to_more; tap_scroll id more_player; pick media a03_tone.mp3; sleep 3
tap desc '^Equalizer$' 3 && {
  tap text '^Use the equalizer$' 2; tap text '^Rock$' 2; sleep 1; shot eq_rock
  adb shell input swipe $(X 50) $(Y 70) $(X 50) $(Y 30) 400; sleep 1; shot eq_bass
  tap text '^Close$' 2
}
sleep 2; playing && log "PASS equalizer on (Rock) and music keeps playing" || log "FAIL equalizer: $(state)"
adb shell am force-stop "$pkg"

# B. Video: subtitles, subtitle size, HW/SW, A-B repeat
to_more; tap_scroll id more_player; pick media v01_two_audio.mp4 || { tap_scroll id more_player; pick media v01_two_audio.mp4; }; sleep 5
controls; tap desc '^Subtitles$' 3 && tap text '^Load subtitle file$' 2 && pick media v01_two_audio.srt && sleep 3
adb shell input tap $(X 50) $(Y 45); sleep 0.5; adb exec-out screencap -p > "$out/b1_subtitle.png"
sleep 2; adb exec-out screencap -p > "$out/b1_subtitle_no_controls.png"
menu && tap text '^Subtitle size$' 3 && { shot b2_subtitle_size; tap text '^150%$' 2 || tap text '^Close$' 2; sleep 2; adb exec-out screencap -p > "$out/b3_subtitle_150.png"; }
controls; tap text '^HW$' 3 && { sleep 4; dump; has '>SW<|text="SW"' && log "PASS decoder switched to SW" || log "INFO SW label not found"; playing && log "PASS video keeps playing on the software decoder" || log "FAIL after SW: $(state)"; shot b4_sw; }
controls; tap text '^SW$' 3 && { sleep 4; playing && log "PASS back to HW and playing" || log "FAIL after HW: $(state)"; }
menu && tap text 'set start' 3; a=$(pos); sleep 3
menu && tap text 'set end' 3; b=$(pos); log "INFO A-B set at $a and $b"
ok=1; for k in 1 2 3 4 5 6 7 8; do sleep 1; p=$(pos); [ -n "$p" ] && { [ "$p" -lt $((a - 1500)) ] || [ "$p" -gt $((b + 1500)) ]; } && ok=0; echo "  pos $p" >> "$out/results.txt"; done
[ -n "$a" ] && [ -n "$b" ] && [ "$ok" = 1 ] && log "PASS A-B repeat stays between A and B" || log "FAIL A-B repeat"
menu && { shot b5_menu_loop; tap text 'turn off' 3 || adb shell input keyevent KEYCODE_BACK; }
adb shell am force-stop "$pkg"

# C. File Manager: Starred, rename, move, share
adb shell appops set "$pkg" MANAGE_EXTERNAL_STORAGE allow
adb shell am start -n "$main" > /dev/null; sleep 3; tap id nav_home 3; tap id home_files 3; sleep 3
tap text '^Internal storage$' 3 && tap_scroll text '^Download$' && tap_scroll text '^media$' && sleep 2
long_press text '^a02_tone.wav$' && tap id files_selection_more 3 && tap text '^Add star$' 3
adb shell input keyevent KEYCODE_BACK; sleep 1; adb shell input keyevent KEYCODE_BACK; sleep 1; adb shell input keyevent KEYCODE_BACK; sleep 2
tap_scroll text '^Starred$' && { sleep 2; shot c1_starred; has 'a02_tone' && log "PASS Starred lists the starred file" || log "FAIL Starred"; adb shell input keyevent KEYCODE_BACK; sleep 1; }
adb shell input swipe $(X 50) $(Y 35) $(X 50) $(Y 75) 400; sleep 1
tap text '^Internal storage$' 3 && tap_scroll text '^Download$' && tap_scroll text '^media$' && sleep 2
long_press text '^v01_two_audio.srt$' && tap id files_selection_more 3 && tap text '^Rename$' 3 && {
  adb shell input keyevent KEYCODE_MOVE_END; for _ in $(seq 1 25); do adb shell input keyevent KEYCODE_DEL; done
  adb shell input text renamed.srt; tap text '^OK$' 3; sleep 2; }
adb shell ls /sdcard/Download/media/ | tr -d '\r' | grep -qx 'renamed.srt' && log "PASS rename" || log "FAIL rename ($(adb shell ls /sdcard/Download/media/ | tr '\n' ' '))"
long_press text '^renamed.srt$' && tap id files_move 3 && { tap text '^Download$' 3; sleep 2; tap id files_paste 3; sleep 3; shot c2_moved; }
{ adb shell ls /sdcard/Download/ | tr -d '\r' | grep -qx 'renamed.srt' && ! adb shell ls /sdcard/Download/media/ | tr -d '\r' | grep -qx 'renamed.srt'; } && log "PASS move" || log "FAIL move"
tap_scroll text '^media$' && sleep 2
long_press text '^a03_tone.mp3$' && tap desc '^Share$' 3 && { sleep 2; shot c3_share; adb shell dumpsys window | grep -E 'mCurrentFocus|mFocusedApp' | grep -qiE 'chooser|resolver|intentresolver' && log "PASS share opens the Android share sheet" || log "FAIL share ($(adb shell dumpsys window | grep mCurrentFocus))"; adb shell input keyevent KEYCODE_BACK; }
adb shell sm list-volumes all | tr -d '\r' >> "$out/results.txt"

log "crashes in log: $(crashes)"
adb logcat -d -b crash > "$out/crash.txt"
