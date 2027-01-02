#!/usr/bin/env bash
source "$(dirname "$0")/lib.sh"
start_app
trim_video() {
  open_ext "$1" "$2"; controls_any; for _ in 1 2 3; do dump; where desc '^More options$' > /dev/null && break; adb shell input tap $(X 50) $(Y 30); sleep 1; done; tap desc '^More options$' 3; tap text '^Trim$' 3; sleep 4
  tap_scroll id trim_start; tap id trim_time_field 3; adb shell input keycombination 113 29; adb shell input text '00:07.500'; tap id trim_time_set
  tap_scroll id trim_end; tap id trim_time_field 3; adb shell input keycombination 113 29; adb shell input text '00:15.250'; tap id trim_time_set
  [ -n "${3:-}" ] && { shot "trim_$3"; xy=$(find_node id trim_preview); adb shell input tap $xy; sleep 2; raw "preview_$3"; adb shell input tap $xy; sleep 1; }
  tap id trim_save; [ -n "${3:-}" ] && raw "saving_$3"; for _ in $(seq 1 40); do dump; where id trim_saved > /dev/null && break; where text 'Could not trim' > /dev/null && break; sleep 2; done
  where id trim_saved > /dev/null && log "PASS trimmed $1" || { log "FAIL trim $1"; shot "trim_fail_${1%%_*}"; }
  [ -n "${3:-}" ] && shot "saved_$3"; adb shell input keyevent KEYCODE_BACK; sleep 1; adb shell input keyevent KEYCODE_BACK; sleep 1; adb shell input keyevent KEYCODE_BACK; sleep 1
}

for f in v07_h264.flv:video/x-flv v06_mpeg4.avi:video/avi v08_h264.ts:video/mp2t; do plays "${f%%:*}" "${f#*:}"; seeks "${f%%:*}"; adb shell input keyevent KEYCODE_BACK; sleep 1; done
trim_video v07_h264.flv video/x-flv flv; trim_video v06_mpeg4.avi video/avi avi
pull_trims; probe_trims
log "crashes: $(crashes)"; adb logcat -d -b crash > "$out/crash.txt"; adb logcat -d | grep -E 'TrimExporter|Caused by' | tail -n 60 > "$out/trimlog.txt"; grep -E 'Caused|ExportEx' "$out/trimlog.txt" | sort -u | head -n 16 | while read -r l; do log "INFO log ${l:0:220}"; done
