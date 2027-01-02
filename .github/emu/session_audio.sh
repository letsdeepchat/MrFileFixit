#!/usr/bin/env bash
source "$(dirname "$0")/lib.sh"
start_app
# 5. An .aac from the File Manager, then Home, mini-player, shade, lock screen
home; tap id home_music; sleep 2; shot library; tap_scroll text 'a01_tone'; sleep 2; shot player
check "aac plays from the library" playing
adb shell input keyevent KEYCODE_BACK; sleep 2; dump; where id mini_player > /dev/null && log "PASS mini-player in the library" || log "FAIL mini-player in the library"; shot mini_library
adb shell input keyevent KEYCODE_BACK; sleep 2; shot mini_home; where id mini_player > /dev/null && log "PASS mini-player on Home" || log "FAIL mini-player on Home"
check "still playing after leaving" playing
tap id mini_play; check "mini-player pauses" paused; tap id mini_play; check "mini-player plays" playing
a=$(pos); tap id mini_player 2; sleep 1; dump; where id audio_player > /dev/null && [ "$(pos)" -ge "$a" ] && log "PASS tap opens the player in place ($a -> $(pos))" || log "FAIL tap on mini-player ($a -> $(pos))"
adb shell input keyevent KEYCODE_BACK; sleep 1
before=$(adb shell dumpsys media_session | grep -m1 -oE 'description=[^,]*, [^,]*'); tap id mini_next; sleep 1
log "INFO next: $before -> $(adb shell dumpsys media_session | grep -m1 -oE 'description=[^,]*, [^,]*')"
adb shell input keyevent KEYCODE_HOME; sleep 1; adb shell cmd statusbar expand-notifications; sleep 2; shot shade
tap desc '^Pause$' 4; check "notification pauses" paused; tap desc '^Play$' 4; check "notification plays" playing; shot shade_again
adb shell dumpsys notification --noredact | grep -A25 "pkg=$pkg" | grep -oE 'actions=[0-9]+|category=[a-z]+|FOREGROUND_SERVICE|android.title=[^)]*\)|android.text=[^)]*\)' | sort -u | while read -r l; do log "INFO notification $l"; done
adb shell cmd statusbar collapse; adb shell input keyevent KEYCODE_SLEEP; sleep 2; adb shell input keyevent KEYCODE_WAKEUP; sleep 2; shot lockscreen
check "plays with the screen locked" playing
tap desc '^Pause$' 3 && check "lock screen pauses" paused
adb shell wm dismiss-keyguard; sleep 1; adb shell cmd statusbar expand-notifications; sleep 2
tap desc '^Stop and close$' 4; sleep 2; adb shell dumpsys media_session | grep -q "package=$pkg" && log "FAIL stop leaves the session" || log "PASS stop ends the session"
adb shell cmd statusbar collapse; home; where id mini_player > /dev/null && log "FAIL mini-player after stop" || log "PASS no mini-player after stop"
# Every format: plays and seeks
plays a03_tone.flac audio/flac; seeks flac; plays a04_hires.flac audio/flac; seeks "flac 24/96"; plays a05_tone.wav audio/wav; seeks "wav 24-bit"
plays a06_tone.m4a audio/mp4; plays a07_alac.m4a audio/mp4; seeks alac; plays a08_tone.opus audio/ogg; seeks opus; plays a09_tone.ogg audio/ogg; seeks vorbis
plays a10_tone.ac3 audio/ac3; seeks ac3; shot ac3; plays a11_tone.eac3 audio/eac3; seeks eac3; plays a01_tone.aac audio/aac; seeks aac
# Closing from the bar
adb shell input keyevent KEYCODE_BACK; home; tap id mini_close 4; sleep 1; adb shell dumpsys media_session | grep -q "package=$pkg" && log "FAIL close leaves the session" || log "PASS close ends the session"
# 7. Trim: exact times typed in, then saved
trim_audio() {
  open_ext "$1" "$2"; tap id player_trim 4; sleep 4
  tap id trim_start; tap id trim_time_field 3; adb shell input keycombination 113 29; adb shell input text '00:10.250'; tap id trim_time_set
  tap id trim_end; tap id trim_time_field 3; adb shell input keycombination 113 29; adb shell input text '00:20.750'; tap id trim_time_set
  [ -n "${3:-}" ] && { shot "trim_$3"; tap id trim_preview; sleep 3; a=$(pos); sleep 9; b=$(pos); log "INFO preview loop $a -> $b"; check "preview stays in the selection" '[ "$a" -ge 10000 ] && [ "$b" -le 21000 ] && [ "$b" -ge 10000 ]'; tap id trim_preview; }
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
