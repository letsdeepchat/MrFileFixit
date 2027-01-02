#!/usr/bin/env bash
# Temporary. Video controls are tested paused: while playing they hide after 3 s, before a scripted tap can land.
. "$(dirname "$0")/lib.sh"
key() { adb shell cmd media_session dispatch "$1"; }
ready() { key pause; sleep 1; controls; }
check() { if eval "$2"; then log "PASS $1"; else log "FAIL $1: $(state)"; fi; }
playing() { state | grep -q PLAYING; }
raw() { adb exec-out screencap -p > "$out/$1.png"; }
vspeed() { ready; tap desc '^Speed ' 3; tap text "^$1\$" 3 last; tap text '^Close$' 3; key play; sleep 2; s=$(speed); key pause; [ "$s" = "$2" ] && log "PASS video speed $1" || log "FAIL video speed $1: $s"; }
adb shell am start -n "$main" > /dev/null; sleep 5; tap id walkthrough_skip 6 || true
adb shell am force-stop "$pkg"

open_ext v01_two_audio.mp4 video/mp4; ready; shot video_paused
# Subtitles first, near the start
ready; tap desc '^Subtitles$' 3 && tap text '^Load subtitle file$' 3 && pick media v01_two_audio.srt; sleep 3
ready; raw subtitle_100
tap desc '^More options$' 3 && tap text '^Subtitle size$' 3 && { shot subtitle_size; tap text '^200%$' 3; tap text '^Close$' 2; sleep 1; raw subtitle_200; }
vspeed 0.25x 0.25; vspeed 4x 4.0; vspeed 1x 1.0
# Decoder
ready; tap text '^HW$' 3; sleep 3; controls; has 'text="SW"' && log "PASS decoder button now says SW" || log "FAIL decoder still HW"
a=$(pos); key play; sleep 5; b=$(pos); key pause; log "INFO SW moved $a -> $b"
[ "$b" -gt $((a + 2000)) ] && log "PASS plays on the software decoder" || log "FAIL no progress on SW"
adb logcat -d | grep -oE 'c2\.(android|goldfish)\.[a-z0-9.]+decoder|OMX\.[A-Za-z0-9.]+' | sort | uniq -c | while read -r l; do log "INFO codec $l"; done
ready; shot video_sw; tap text '^SW$' 3; sleep 2; controls; has 'text="HW"' && log "PASS decoder back to HW" || log "FAIL decoder back to HW"
# A-B repeat
ready; tap desc '^More options$' 3; tap text 'set start' 3; a=$(pos)
key play; sleep 4; key pause; sleep 1; controls; tap desc '^More options$' 3; tap text 'set end' 3; b=$(pos); log "INFO A=$a B=$b"
key play; ok=1; jumps=0; prev=0
for _ in $(seq 1 14); do sleep 1; p=$(pos); p=${p:-0}; [ "$p" -lt $((a - 700)) ] || [ "$p" -gt $((b + 1500)) ] && ok=0; [ "$p" -lt "$prev" ] && jumps=$((jumps + 1)); prev=$p; done
check "A-B repeat stays in range and loops ($jumps jumps back)" '[ "$ok" = 1 ] && [ "$jumps" -ge 1 ]'
ready; tap desc '^More options$' 3; shot loop_menu; tap text 'turn off' 3
# Screenshot, lock
ready; tap desc '^Screenshot$' 3; sleep 2
adb shell content query --uri content://media/external/images/media --projection _display_name:relative_path | grep -q 'Mr File Fixit' && log "PASS screenshot saved" || log "FAIL screenshot"
ready; tap desc '^Lock the screen$' 3; dump; has 'Unlock the screen' && ! has 'More options' && log "PASS lock hides the controls" || log "FAIL lock"
shot locked; tap desc '^Unlock the screen$' 3; dump; has 'More options' && log "PASS unlock brings them back" || log "FAIL unlock"
# Play as audio: starts from a playing video, then Home
ready; xy=$(find_node desc '^Play as audio$' 3); log "INFO play as audio at $xy"
key play; sleep 0.5; adb shell input tap $xy; sleep 2; raw play_as_audio
a=$(pos); adb shell input keyevent KEYCODE_HOME; sleep 5; b=$(pos)
check "play as audio keeps playing after Home ($a -> $b)" 'playing && [ "$b" -gt $((a + 2000)) ]'
adb shell am force-stop "$pkg"
log "crashes: $(crashes)"; adb logcat -d -b crash > "$out/crash.txt"
