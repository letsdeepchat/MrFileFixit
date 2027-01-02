#!/usr/bin/env bash
source "$(dirname "$0")/lib.sh"
start_app
for f in v01_eac3_ac3_dts.mkv:video/x-matroska v02_eac3_ac3.mp4:video/mp4 v03_hevc10.mp4:video/mp4 v04_av1.mkv:video/x-matroska v05_vp9.webm:video/webm v06_mpeg4.avi:video/avi v07_h264.flv:video/x-flv v08_h264.ts:video/mp2t v09_truehd.mkv:video/x-matroska; do
  plays "${f%%:*}" "${f#*:}"; raw "${f:0:3}"
done
# 6. Language switching while it plays
switch() {
  open_ext "$1" "$2"; for lang in Hindi ${3:-} English; do
    controls_any; tap desc '^Audio track$' 3; [ "$lang" = Hindi ] && raw tracks; tap text "^$lang" 3; sleep 2; a=$(pos); sleep 2; b=$(pos)
    [ "${b:-0}" -gt $((${a:-0} + 1000)) ] && log "PASS $1 switched to $lang ($a -> $b)" || log "FAIL $1 switch to $lang ($a -> $b)"
  done
}
switch v01_eac3_ac3_dts.mkv video/x-matroska Tamil; switch v02_eac3_ac3.mp4 video/mp4
# Play as audio, then out of the player
controls_any; tap desc '^Play as audio$' 3; sleep 1; adb shell input keyevent KEYCODE_BACK; sleep 2; home; shot play_as_audio_home
check "play as audio goes on in the mini-player" 'playing && where id mini_player > /dev/null'
adb shell cmd statusbar expand-notifications; sleep 2; raw video_shade; adb shell cmd statusbar collapse; tap id mini_close
# A video left with Back: paused in the bar; play gives its sound, tap its picture where it was
open_ext v10_plain.mp4 video/mp4; sleep 3; a=$(pos); adb shell input keyevent KEYCODE_BACK; sleep 2; home; shot video_left
where id mini_player > /dev/null && ! playing && log "PASS a left video waits in the mini-player" || log "FAIL left video"
tap id mini_play; sleep 2; check "its sound plays from the bar ($a -> $(pos))" playing; tap id mini_player; sleep 2; raw video_back; check "picture back in place" '[ "$(pos)" -ge "$a" ]'
adb shell input keyevent KEYCODE_BACK; home; tap id mini_close 3
trim_video() {
  open_ext "$1" "$2"; controls_any; tap desc '^More options$' 3; tap text '^Trim$' 3; sleep 4
  tap_scroll id trim_start; tap id trim_time_field 3; adb shell input keycombination 113 29; adb shell input text '00:07.500'; tap id trim_time_set
  tap_scroll id trim_end; tap id trim_time_field 3; adb shell input keycombination 113 29; adb shell input text '00:15.250'; tap id trim_time_set
  [ -n "${3:-}" ] && { shot "trim_$3"; tap id trim_preview; sleep 2; raw "preview_$3"; tap id trim_preview; }
  tap id trim_save; [ -n "${3:-}" ] && raw "saving_$3"; for _ in $(seq 1 40); do dump; where id trim_saved > /dev/null && break; where text 'Could not trim' > /dev/null && break; sleep 2; done
  where id trim_saved > /dev/null && log "PASS trimmed $1" || { log "FAIL trim $1"; shot "trim_fail_${1%%_*}"; }
  [ -n "${3:-}" ] && shot "saved_$3"; adb shell input keyevent KEYCODE_BACK; sleep 1; adb shell input keyevent KEYCODE_BACK; sleep 1; adb shell input keyevent KEYCODE_BACK; sleep 1
}
trim_video v10_plain.mp4 video/mp4 light; home; tap id nav_more; tap text '^Dark$'; trim_video v01_eac3_ac3_dts.mkv video/x-matroska dark
for f in v03_hevc10.mp4:video/mp4 v04_av1.mkv:video/x-matroska v05_vp9.webm:video/webm v06_mpeg4.avi:video/avi v07_h264.flv:video/x-flv v08_h264.ts:video/mp2t v09_truehd.mkv:video/x-matroska; do trim_video "${f%%:*}" "${f#*:}"; done
pull_trims; probe_trims
log "crashes: $(crashes)"; adb logcat -d -b crash > "$out/crash.txt"; adb logcat -d | grep -E 'TrimExporter|Caused by' | tail -n 60 > "$out/trimlog.txt"; grep -E 'Caused|ExportEx' "$out/trimlog.txt" | sort -u | head -n 16 | while read -r l; do log "INFO log ${l:0:220}"; done
