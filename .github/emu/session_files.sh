#!/usr/bin/env bash
# Temporary: equalizer, then File Manager rename, move and the new-folder dialog.
. "$(dirname "$0")/lib.sh"
m=/sdcard/Download/media
there() { adb shell ls "$1" 2> /dev/null | tr -d '\r' | grep -qxF "$2"; }
adb shell am start -n "$main" > /dev/null; sleep 5; tap id walkthrough_skip 6 || true
adb shell am force-stop "$pkg"
open_ext a03_tone.mp3 audio/mpeg
tap desc '^Equalizer$' 5; shot eq_off
xy=$(python3 -I - /tmp/ui.xml <<'PY'
import re,sys,xml.etree.ElementTree as E
for n in E.parse(sys.argv[1]).getroot().iter('node'):
    if n.get('checkable')=='true':
        a=list(map(int,re.findall(r'\d+',n.get('bounds'))));print((a[0]+a[2])//2,(a[1]+a[3])//2);break
PY
); adb shell input tap $xy; sleep 1; tap text '^Rock$' 3; sleep 1; shot eq_rock
adb shell dumpsys media.audio_flinger > "$out/flinger.txt"; grep -iE 'equalizer|bass' "$out/flinger.txt" | head -4 | while read -r l; do log "INFO flinger $l"; done
grep -qi equalizer "$out/flinger.txt" && log "PASS Android reports the equalizer effect attached" || log "FAIL no equalizer effect in audioflinger"
state | grep -q PLAYING && log "PASS music keeps playing with the equalizer" || log "FAIL equalizer playback: $(state)"
adb shell am force-stop "$pkg"

adb shell appops set "$pkg" MANAGE_EXTERNAL_STORAGE allow
adb shell am start -n "$main" > /dev/null; sleep 4; tap id home_files 5; sleep 3
tap text '^Internal storage$' 3; tap_scroll text '^Download$'; tap_scroll text '^media$'; sleep 2
long_press text '^v01_two_audio.srt$' && tap id files_selection_more 3 && tap text '^Rename$' 3
shot rename_dialog; adb shell input text renamed; sleep 1; tap text '^OK$' 3; sleep 2
there $m renamed.srt && ! there $m v01_two_audio.srt && log "PASS rename keeps the extension" || log "FAIL rename: $(adb shell ls $m | tr '\r\n' '  ')"
long_press text '^renamed.srt$' && tap id files_move 3; tap text '^Download$' 3; sleep 2; shot move_bar; tap id files_paste 3; sleep 3; shot moved
there /sdcard/Download renamed.srt && ! there $m renamed.srt && log "PASS move" || log "FAIL move"
tap id files_menu 3; tap text '^New folder$' 3; adb shell input text Typed; sleep 1; tap text '^OK$' 3; sleep 2
there /sdcard/Download Typed && log "PASS new folder opens ready to type" || log "FAIL new folder"
log "volumes: $(adb shell sm list-volumes all | tr '\r\n' '  ')"
log "crashes: $(crashes)"; adb logcat -d -b crash > "$out/crash.txt"
