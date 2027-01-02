#!/usr/bin/env bash
source "$(dirname "$0")/lib.sh"
adb shell cmd overlay enable com.android.internal.systemui.navbar.gestural; sleep 3
start_app
kbd() { adb shell dumpsys input_method | grep -oE 'mInputShown=(true|false)' | head -n1; }
ison() { dump; for i in home exam_list top_bar_back exam_search nav_pdf; do where id "$i" > /dev/null && printf '%s ' "$i"; done; }
on_home() { where id home > /dev/null; }
back() { case "$1" in gesture) adb shell input swipe 0 $(Y 50) $(X 60) $(Y 50) 200;; key) adb shell input keyevent KEYCODE_BACK;; esac; sleep 2; }
turn() { adb shell settings put system user_rotation "$1"; sleep 4; raw "$2"; }
adb shell settings put system accelerometer_rotation 0
for how in gesture key gesture key; do
  tap_scroll id home_exam; sleep 1; k=$(kbd); [ "$k" = mInputShown=false ] && log "PASS exam opens without keyboard ($how)" || log "FAIL exam opens: $k ($how)"
  back $how; dump; on_home && log "PASS one $how back returns to Home" || { log "FAIL $how back: [$(ison)]"; home; }
done
# Searching still works, and an exam opened and left again does not bring the keyboard up.
tap_scroll id home_exam; tap id exam_search; log "INFO search tapped: $(kbd)"; adb shell input text gate; sleep 2; raw exam_search
adb shell input keyevent KEYCODE_BACK; sleep 1; tap text '^GATE' 3; raw exam_detail; back gesture; log "INFO back from exam: [$(ison)] $(kbd)"
turn 1 exam_landscape; turn 0 exam_portrait; log "INFO exam portrait [$(ison)] $(kbd)"
home; tap id nav_pdf; raw pdf_portrait0; turn 1 pdf_landscape; turn 0 pdf_portrait
tap text '^Merge' 3; raw pdf_tool; turn 1 pdf_tool_landscape; turn 0 pdf_tool_portrait; back gesture; raw pdf_after_back; log "INFO pdf after back [$(ison)]"
turn 1 pdf_land2; tap text '^Merge' 3; turn 0 pdf_land_tool_portrait; back gesture; raw pdf_after_back2
home; turn 1 home_land; turn 0 home_port; tap id nav_pdf; raw pdf_end
log "crashes: $(crashes)"; adb logcat -d -b crash > "$out/crash.txt"
