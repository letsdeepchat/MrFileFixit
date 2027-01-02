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
raw_dump() { adb shell rm -f /sdcard/ui.xml; timeout 15 adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1; adb shell cat /sdcard/ui.xml > /tmp/ui.xml 2> /dev/null; }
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

start_app() {
  adb shell appops set "$pkg" MANAGE_EXTERNAL_STORAGE allow
  adb shell am start -n "$main" > /dev/null; sleep 5; tap id walkthrough_skip 6 || true
}
key() { adb shell cmd media_session dispatch "$1"; }
playing() { state | grep -q PLAYING; }
paused() { state | grep -q PAUSED; }
check() { if eval "$2"; then log "PASS $1"; else log "FAIL $1: $(state)"; fi; }
raw() { n=$((n + 1)); adb exec-out screencap -p > "$out/$(printf '%03d' "$n")_$1.png"; }
home() { adb shell am start -n "$main" > /dev/null; sleep 2; for _ in 1 2 3 4; do dump; where id nav_home > /dev/null && where id home > /dev/null && return; adb shell input keyevent KEYCODE_BACK; sleep 1; done; tap id nav_home 2; }
dark() { adb shell cmd uimode night yes; }
# Opens a file in the app's own player, the way the File Manager does, and checks that it plays and seeks.
plays() {
  local file="$1" mime="$2" a b
  adb logcat -c; open_ext "$file" "$mime"; sleep 1; a=$(pos); sleep 2; b=$(pos)
  playing && [ "${b:-0}" -gt $((${a:-0} + 1000)) ] && log "PASS plays $file ($a -> $b)" || log "FAIL plays $file ($a -> $b): $(state)"
  adb logcat -d | grep -oE '(c2\.[a-z]+|OMX)\.[A-Za-z0-9.]*decoder|Switched to software|PlaybackException[^)]*' | sort -u | head -n 5 | while read -r l; do log "INFO $file uses $l"; done
}
seeks() {
  local a b; key pause; controls_any; a=$(pos); tap desc '^Forward 10 seconds$' 3; b=$(pos)
  [ "${b:-0}" -gt $((${a:-0} + 8000)) ] && log "PASS seeks $1 ($a -> $b)" || log "FAIL seeks $1 ($a -> $b)"
}
controls_any() { key pause; sleep 1; dump; where desc '^Forward 10 seconds$' > /dev/null || { adb shell input tap $(X 50) $(Y 30); sleep 1; }; }
# The newest trimmed copies, pulled for ffprobe on the runner.
pull_trims() { mkdir -p "$out/trims"; for d in Music Movies Download; do adb pull "/sdcard/$d/Mr File Fixit" "$out/trims/$d" > /dev/null 2>&1; done; }
probe_trims() {
  find "$out/trims" -type f | sort | while read -r f; do
    d=$(ffprobe -v error -show_entries format=duration -of csv=p=0 "$f"); c=$(ffprobe -v error -show_entries stream=codec_name -of csv=p=0 "$f" | tr '\n' '+')
    e=$(ffmpeg -nostdin -v error -i "$f" -f null - 2>&1 | wc -l); log "INFO trimmed $(basename "$f") $d s $c decode errors: $e"
  done
}
