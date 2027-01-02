#!/usr/bin/env bash
source "$(dirname "$0")/lib.sh"
start_app
# 7. Trim: exact times typed in, then saved
trim_audio() {
  open_ext "$1" "$2"; key pause; sleep 1; tap id player_trim 4; sleep 4
  tap id trim_start; tap id trim_time_field 3; adb shell input keycombination 113 29; adb shell input text '00:10.250'; tap id trim_time_set
  tap id trim_end; tap id trim_time_field 3; adb shell input keycombination 113 29; adb shell input text '00:20.750'; tap id trim_time_set
  [ -n "${3:-}" ] && { shot "trim_$3"; xy=$(find_node id trim_preview); adb shell input tap $xy; sleep 3; raw "looping_$3"; a=$(pos); sleep 9; b=$(pos); log "INFO preview loop $a -> $b"; check "preview stays in the selection" '[ "$a" -ge 10000 ] && [ "$b" -le 21000 ] && [ "$b" -ge 10000 ]'; adb shell input tap $xy; sleep 1; check "preview stops" paused; }
  tap id trim_save; sleep 4; dump; where id trim_saved > /dev/null && log "PASS trimmed $1" || { log "FAIL trim $1"; shot "trim_fail_${1%.*}"; }
  [ -n "${3:-}" ] && { shot "trim_saved_$3"; tap id trim_open; sleep 2; check "trimmed copy opens" playing; }
  adb shell input keyevent KEYCODE_BACK; sleep 1; adb shell input keyevent KEYCODE_BACK; sleep 1
}
sum=$(adb shell md5sum /sdcard/Download/media/a0* /sdcard/Download/media/a1*)
trim_audio a02_tone.mp3 audio/mpeg light; home; tap id nav_more; tap text '^Dark$'; trim_audio a01_tone.aac audio/aac dark
for f in a03_tone.flac:audio/flac a05_tone.wav:audio/wav a06_tone.m4a:audio/mp4 a07_alac.m4a:audio/mp4 a08_tone.opus:audio/ogg a09_tone.ogg:audio/ogg a10_tone.ac3:audio/ac3 a11_tone.eac3:audio/eac3; do trim_audio "${f%%:*}" "${f#*:}"; done
[ "$sum" = "$(adb shell md5sum /sdcard/Download/media/a0* /sdcard/Download/media/a1*)" ] && log "PASS originals untouched" || log "FAIL originals changed"
pull_trims; probe_trims
log "crashes: $(crashes)"; adb logcat -d -b crash > "$out/crash.txt"; adb logcat -d | grep -E 'TrimExporter|PlaybackException' | tail -n 40 > "$out/trimlog.txt"; grep -E 'Caused|ExportEx' "$out/trimlog.txt" | head -n 12 | while read -r l; do log "INFO log ${l:0:220}"; done
