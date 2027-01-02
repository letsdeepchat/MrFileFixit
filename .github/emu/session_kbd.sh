#!/usr/bin/env bash
source "$(dirname "$0")/lib.sh"
adb shell cmd overlay enable com.android.internal.systemui.navbar.gestural; sleep 3
adb shell am start -n "$main" > /dev/null; sleep 5; tap id walkthrough_skip 6 || true
kbd() { adb shell dumpsys input_method | grep -oE 'mInputShown=(true|false)' | head -n1; }
touch() { adb shell dumpsys window | grep -oiE 'mInTouchMode=[a-z]+' | head -n1; }
open_tile() { for _ in 1 2 3 4; do dump; where id "$1" > /dev/null && break; adb shell input swipe $(X 50) $(Y 70) $(X 50) $(Y 30) 600; sleep 1; done; adb shell input tap $(where id "$1"); sleep 3; }
ison() { dump; for i in home exam_list top_bar_back exit_dialog; do where id "$i" > /dev/null && printf '%s ' "$i"; done; }
visit() { # label, how to go back
  open_tile "$2"; log "INFO $1 $2 open: $(kbd) $(touch)"; raw "$1_$2"
  case "$1" in button) tap id top_bar_back;; gesture) adb shell input swipe 0 $(Y 50) $(X 60) $(Y 50) 200; sleep 2;; key) adb shell input keyevent KEYCODE_BACK; sleep 2;; esac
  log "INFO $1 $2 after back: [$(ison)] $(kbd) $(touch)"
}
for how in button gesture key button gesture; do for t in home_resume home_exam home_zip home_exam; do visit $how $t; done; dump; where id home > /dev/null || tap id top_bar_back; done
log "crashes: $(crashes)"; adb logcat -d -b crash > "$out/crash.txt"
