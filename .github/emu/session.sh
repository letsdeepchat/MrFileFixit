#!/usr/bin/env bash
# Temporary scripted emulator check of the sponsor preview and player changes. Never stops on a failed step.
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
where() { python3 -I "$here/find.py" /tmp/ui.xml "$1" "$2"; }
find_node() { local tries="${3:-8}" xy; for ((i = 0; i < tries; i++)); do dump; xy=$(where "$1" "$2") && { echo "$xy"; return 0; }; sleep 1; done; return 1; }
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

# 1. Launch screen
adb shell am start -n "$main" > /dev/null
sleep 0.5; adb exec-out screencap -p > "$out/000_splash.png"
sleep 4
tap id walkthrough_skip 10 && log "INFO walkthrough skipped" || true
shot home

# 2. Sponsor preview, light then dark
for mode in light dark; do
  [ "$mode" = dark ] && { adb shell cmd uimode night yes; sleep 3; }
  to_more
  tap_scroll id more_support && tap_scroll id support_become_sponsor && tap_scroll id sponsor_preview_button
  sleep 1.2; shot "sponsor_preview_${mode}"
  find_node id sponsor_logo 2 > /dev/null || find_node desc 'Lokira' 1 > /dev/null
  grep -q 'Lokira Labs' /tmp/ui.xml && log "PASS sponsor preview shows Lokira Labs ($mode)" || log "FAIL sponsor preview text ($mode)"
  sleep 1.5; shot "sponsor_preview_${mode}_b"
  adb shell input keyevent KEYCODE_BACK; sleep 2; dump
  where id sponsor_preview_button > /dev/null && log "PASS back returns to Become a sponsor ($mode)" || log "FAIL back did not return ($mode)"
  shot "sponsor_screen_${mode}"
done
adb shell cmd uimode night no; sleep 2
adb shell am force-stop "$pkg"

# 3. Audio seek and speed on AAC, WAV and MP3
check_audio() {
  local file="$1" label="$2"
  to_more; tap_scroll id more_player || return
  pick media "$file" || { log "FAIL $label: could not pick"; return; }
  sleep 4; shot "audio_${label}"
  local p0 p1 p2 p3 s
  p0=$(pos); tap desc '^Forward 10 seconds$' 3; sleep 1; p1=$(pos)
  tap desc '^Forward 10 seconds$' 3; sleep 1; p2=$(pos)
  log "INFO $label positions: start=$p0 after+10=$p1 after+10=$p2"
  if [ -n "$p0" ] && [ -n "$p2" ] && [ "$p2" -ge $((p0 + 15000)) ]; then log "PASS $label +10 s goes forward"; else log "FAIL $label +10 s ($p0 -> $p2)"; fi
  tap desc '^Back 10 seconds$' 3; sleep 1; p3=$(pos)
  if [ -n "$p3" ] && [ "$p3" -lt "$p2" ] && [ "$p3" -ge $((p2 - 12000)) ]; then log "PASS $label -10 s goes back ($p2 -> $p3)"; else log "FAIL $label -10 s ($p2 -> $p3)"; fi
  tap id player_speed 3 || tap text '^Speed ' 3
  tap text '^2x$' 3; shot "audio_${label}_speed"; tap text '^Close$' 2
  s=$(speed); [ "$s" = "2.0" ] && log "PASS $label speed 2x applied" || log "FAIL $label speed after 2x: $s"
  tap desc '^Forward 10 seconds$' 3; sleep 1
  s=$(speed); [ "$s" = "2.0" ] && log "PASS $label speed kept after seek" || log "FAIL $label speed after seek: $s"
  local a b; a=$(pos); sleep 4; b=$(pos)
  log "INFO $label 4 s wall clock at 2x moved $((b - a)) ms"
  tap id player_speed 3 || tap text '^Speed ' 3; tap text '^3x$' 3; tap text '^Close$' 2
  s=$(speed); [ "$s" = "3.0" ] && log "PASS $label speed 3x" || log "FAIL $label speed 3x: $s"
  tap id player_speed 3 || tap text '^Speed ' 3; tap text '^Reset$' 2; tap text '^Close$' 2
  adb shell input keyevent KEYCODE_BACK; sleep 1
}
check_audio a01_tone.aac aac
check_audio a02_tone.wav wav
check_audio a03_tone.mp3 mp3

# 4. Music extras
to_more; tap_scroll id more_player; pick media a03_tone.mp3; sleep 3
tap desc '^Equalizer$' 3 && { shot eq_dialog; tap text '^Close$' 2; }
tap desc '^Sleep timer$' 3 && { shot sleep_dialog; tap text '^15 minutes$' 2; }
tap desc '^Sleep timer$' 3 && { shot sleep_set; grep -q 'Pauses in' /tmp/ui.xml && log "PASS sleep timer counts down" || log "FAIL sleep timer"; tap text '^Off$' 2; }
tap desc '^Queue$' 3 && { shot queue; tap text '^Close$' 2; }
tap desc '^Media info$' 3 && { shot media_info; grep -q 'Sample rate' /tmp/ui.xml && log "PASS media info shows audio details" || log "FAIL media info"; tap text '^Close$' 2; }
adb shell input keyevent KEYCODE_BACK; sleep 1
adb shell am force-stop "$pkg"

# 5. Video player
to_more; tap_scroll id more_player; pick media v01_two_audio.mp4; sleep 5
adb shell input tap $(X 50) $(Y 50); sleep 1; shot video_controls
p0=$(pos); tap desc '^Forward 10 seconds$' 3; sleep 1; p1=$(pos); log "INFO video +10: $p0 -> $p1"
adb shell input tap $(X 50) $(Y 50); sleep 1
tap id player_speed 3 || tap desc '^Speed ' 3; shot video_speed; tap text '^0.25x$' 2; tap text '^Close$' 2
s=$(speed); [ "$s" = "0.25" ] && log "PASS video speed 0.25x" || log "INFO video speed: $s"
tap desc '^Speed ' 3; tap text '^4x$' 2; tap text '^Close$' 2
s=$(speed); [ "$s" = "4.0" ] && log "PASS video speed 4x" || log "INFO video speed: $s"
tap desc '^Speed ' 3; tap text '^1x$' 2; tap text '^Close$' 2
adb shell input tap $(X 50) $(Y 50); sleep 1
for i in 1 2 3; do tap desc 'Fit to screen|Stretch|Zoom and crop|100%' 2; sleep 0.5; shot "video_aspect_$i"; done
adb shell input tap $(X 50) $(Y 50); sleep 1
tap desc '^More options$' 3 && { shot video_menu; adb shell input keyevent KEYCODE_BACK; }
tap desc '^Audio track$' 3 && { shot video_audio_tracks; tap text 'Hindi' 2 || adb shell input keyevent KEYCODE_BACK; }
adb shell input tap $(X 50) $(Y 50); sleep 1
tap desc '^Subtitles$' 3 && tap text '^Load subtitle file$' 2 && pick media v01_two_audio.srt && { sleep 3; shot video_subtitle; }
adb shell input tap $(X 50) $(Y 50); sleep 1
tap desc '^Screenshot$' 3 && { sleep 2; shot video_screenshot_toast; }
adb shell content query --uri content://media/external/images/media --projection _display_name:relative_path | grep -i 'Mr File Fixit' && log "PASS screenshot in Pictures/Mr File Fixit" || log "FAIL screenshot not in MediaStore"
adb shell input tap $(X 50) $(Y 50); sleep 1
tap desc '^Lock the screen$' 3 && { shot video_locked; adb shell input tap $(X 50) $(Y 50); sleep 1; tap desc '^Unlock the screen$' 3; }
adb shell input tap $(X 50) $(Y 50); sleep 1
tap desc '^Play as audio$' 3 && { sleep 2; shot video_as_audio; }
adb shell input keyevent KEYCODE_HOME; sleep 4
st=$(state); echo "$st" | grep -q 'PLAYING' && log "PASS play as audio keeps playing in the background" || log "FAIL play as audio background: $st"
adb shell am start -n "$main" > /dev/null; sleep 2
log "crashes in log: $(crashes)"
adb logcat -d -b crash > "$out/crash.txt"
adb logcat -d | grep -E "mrfilefixit|ExoPlayer|MediaCodec" | tail -300 > "$out/player_log.txt"
