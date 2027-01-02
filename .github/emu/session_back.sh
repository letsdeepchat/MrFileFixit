#!/usr/bin/env bash
source "$(dirname "$0")/lib.sh"
adb shell am start -n "$main" > /dev/null; sleep 5; tap id walkthrough_skip 6 || true
state_of() { dump; for i in home exam_list resume_home main_pager exit_dialog top_bar_back; do where id "$i" > /dev/null && printf '%s ' "$i"; done; }
round() { # label tag wait-before-back
  for _ in 1 2 3 4; do dump; where id "$2" > /dev/null && break; adb shell input swipe $(X 50) $(Y 70) $(X 50) $(Y 30) 600; sleep 1; done
  xy=$(where id "$2"); adb shell input tap $xy; sleep "$3"; local open back1 back2
  [ "$1" = dumped ] && open=$(state_of)
  adb logcat -c; adb shell input keyevent KEYCODE_BACK; sleep 2; back1=$(state_of); raw "$1_$2_$3"
  log "INFO $1 $2 wait $3: open [${open:-}] after back [$back1]"
  if ! where id main_pager > /dev/null; then
    adb logcat -d | grep -iE "back|CoreBackPreview|InputDispatcher|ANR|Skipped" | tail -n 25 | while read -r l; do log "INFO log $l"; done
    adb shell dumpsys window | grep -iE "mCurrentFocus|OnBackInvoked" | while read -r l; do log "INFO win $l"; done
    sleep 5; log "INFO later [$(state_of)]"; adb shell input keyevent KEYCODE_BACK; sleep 2; log "INFO second back [$(state_of)]"
  fi
}
for t in home_resume home_exam; do round smoke $t 3; done
for w in 1 3 8; do for t in home_exam home_resume home_zip home_exam; do round dumped $t $w; done; done
plays a10_tone.ac3 audio/ac3; seeks ac3; plays a07_alac.m4a audio/mp4
adb logcat -d | grep -iE "ffmpeg|UnsatisfiedLink|NoSuchMethod" | head -n 8 | while read -r l; do log "INFO log $l"; done
log "crashes: $(crashes)"; adb logcat -d -b crash > "$out/crash.txt"
