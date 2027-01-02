#!/usr/bin/env bash
source "$(dirname "$0")/lib.sh"
start_app
# 5. An .aac from the File Manager, then Home, mini-player, shade, lock screen
home; tap id home_music; sleep 2; shot library; tap text '^All$' 4; tap_scroll text 'a01_tone'; sleep 2; raw player
check "aac plays from the library" playing
adb shell input keyevent KEYCODE_BACK; sleep 2; dump; where id mini_player > /dev/null && log "PASS mini-player in the library" || log "FAIL mini-player in the library"; shot mini_library
adb shell input keyevent KEYCODE_BACK; sleep 2; shot mini_home; where id mini_player > /dev/null && log "PASS mini-player on Home" || log "FAIL mini-player on Home"
check "still playing after leaving" playing
tap id mini_play; check "mini-player pauses" paused; tap id mini_play; check "mini-player plays" playing
a=$(pos); tap id mini_player 2; sleep 1; key pause; sleep 1; dump; key play; where id audio_player > /dev/null && [ "$(pos)" -ge "$a" ] && log "PASS tap opens the player in place ($a -> $(pos))" || log "FAIL tap on mini-player ($a -> $(pos))"
adb shell input keyevent KEYCODE_BACK; sleep 1
before=$(adb shell dumpsys media_session | grep -m1 -oE 'description=[^,]*, [^,]*'); tap id mini_next; sleep 1
log "INFO next: $before -> $(adb shell dumpsys media_session | grep -m1 -oE 'description=[^,]*, [^,]*')"
adb shell input keyevent KEYCODE_HOME; sleep 1; adb shell cmd statusbar expand-notifications; sleep 2; shot shade
adb shell input tap $(X 83) $(Y 31); sleep 2; check "notification pauses" paused; tap desc '^Play$' 4; check "notification plays" playing; shot shade_again
adb shell dumpsys notification --noredact | grep -A25 "pkg=$pkg" | grep -oE 'actions=[0-9]+|category=[a-z]+|FOREGROUND_SERVICE|android.title=[^)]*\)|android.text=[^)]*\)' | sort -u | while read -r l; do log "INFO notification $l"; done
adb shell cmd statusbar collapse; adb shell locksettings set-disabled false; adb shell input keyevent KEYCODE_SLEEP; sleep 2; adb shell input keyevent KEYCODE_WAKEUP; sleep 2; shot lockscreen
check "plays with the screen locked" playing
key pause; sleep 1; dump; tap desc '^Play$' 3; check "lock screen plays" playing
adb shell wm dismiss-keyguard; sleep 1; adb shell cmd statusbar expand-notifications; sleep 2
tap desc '^Stop and close$' 4; sleep 2; adb shell dumpsys media_session | grep -q "package=$pkg" && log "FAIL stop leaves the session" || log "PASS stop ends the session"
adb shell cmd statusbar collapse; home; where id mini_player > /dev/null && log "FAIL mini-player after stop" || log "PASS no mini-player after stop"
log "crashes: $(crashes)"; adb logcat -d -b crash > "$out/crash.txt"
