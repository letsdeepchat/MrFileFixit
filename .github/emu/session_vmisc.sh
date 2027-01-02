#!/usr/bin/env bash
source "$(dirname "$0")/lib.sh"
start_app
# 6. Language switching while it plays
switch() {
  open_ext "$1" "$2"; for lang in Hindi ${3:-} English; do
    controls_any; tap desc '^Audio track$' 3; [ "$lang" = Hindi ] && raw tracks; tap text "^$lang" 3; sleep 1; key play; sleep 1; a=$(pos); sleep 2; b=$(pos)
    [ "${b:-0}" -gt $((${a:-0} + 1000)) ] && log "PASS $1 switched to $lang ($a -> $b)" || log "FAIL $1 switch to $lang ($a -> $b)"
  done
}
switch v01_eac3_ac3_dts.mkv video/x-matroska Tamil; switch v02_eac3_ac3.mp4 video/mp4
# Play as audio, then out of the player
controls_any; tap desc '^Play as audio$' 3; key play; sleep 1; adb shell input keyevent KEYCODE_BACK; sleep 2; home; shot play_as_audio_home
check "play as audio goes on in the mini-player" 'playing && where id mini_player > /dev/null'
adb shell cmd statusbar expand-notifications; sleep 2; raw video_shade; adb shell cmd statusbar collapse; tap id mini_close
# A video left with Back: paused in the bar; play gives its sound, tap its picture where it was
open_ext v10_plain.mp4 video/mp4; sleep 3; a=$(pos); adb shell input keyevent KEYCODE_BACK; sleep 2; home; shot video_left
where id mini_player > /dev/null && ! playing && log "PASS a left video waits in the mini-player" || log "FAIL left video"
tap id mini_play; sleep 2; check "its sound plays from the bar ($a -> $(pos))" playing; tap id mini_player; sleep 2; raw video_back; check "picture back in place" '[ "$(pos)" -ge "$a" ]'
adb shell input keyevent KEYCODE_BACK; home; tap id mini_close 3
log "crashes: $(crashes)"; adb logcat -d -b crash > "$out/crash.txt"
