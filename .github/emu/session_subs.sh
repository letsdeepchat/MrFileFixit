#!/usr/bin/env bash
# Temporary: external and embedded subtitles, and whether the equalizer effect is active.
. "$(dirname "$0")/lib.sh"
key() { adb shell cmd media_session dispatch "$1"; }
ready() { key pause; sleep 1; controls; }
raw() { adb exec-out screencap -p > "$out/$1.png"; }
adb shell am start -n "$main" > /dev/null; sleep 5; tap id walkthrough_skip 6 || true
adb shell am force-stop "$pkg"
open_ext v01_two_audio.mp4 video/mp4; ready
tap desc '^Subtitles$' 3 && tap text '^Load subtitle file$' 3; sleep 3
if ! find_node text '^s01_ext' 3 > /dev/null; then tap desc '^Show roots$' 4; tap text '^Downloads?$' 4; tap text '^media$' 4; fi
tap_scroll text '^s01_ext'; sleep 1; raw ext_toast; sleep 3; ready; raw ext_100
tap desc '^Subtitles$' 3; shot ext_menu; has 's01_external' && log "PASS external subtitle track is listed" || log "FAIL external track not listed"
adb shell input keyevent KEYCODE_BACK; sleep 1
ready; tap desc '^More options$' 3; tap text '^Subtitle size$' 3; tap text '^200%$' 3; sleep 1; raw ext_200
ready; tap desc '^Subtitles$' 3; tap text '^Off$' 3; sleep 1; raw ext_off
adb shell am force-stop "$pkg"
open_ext v03_embedded.mkv video/x-matroska; ready; raw emb_default
tap desc '^Subtitles$' 3; shot emb_menu; tap text 'English' 3; sleep 2; ready; raw emb_on
adb shell am force-stop "$pkg"
open_ext a03_tone.mp3 audio/mpeg
adb shell dumpsys media.audio_flinger > "$out/fl_off.txt"
tap desc '^Equalizer$' 5; dump
xy=$(python3 -I -c "
import re,xml.etree.ElementTree as E
for n in E.parse('/tmp/ui.xml').getroot().iter('node'):
    if n.get('checkable')=='true':
        a=list(map(int,re.findall(r'\d+',n.get('bounds'))));print((a[0]+a[2])//2,(a[1]+a[3])//2);break
"); adb shell input tap $xy; sleep 1; tap text '^Rock$' 3; sleep 2
adb shell dumpsys media.audio_flinger > "$out/fl_on.txt"
log "INFO chains $(grep -c 'Effect ID' "$out/fl_off.txt") before, $(grep -c 'Effect ID' "$out/fl_on.txt") after"
grep -A12 'Effect ID' "$out/fl_on.txt" | head -40 | while read -r l; do log "INFO fx $l"; done
log "crashes: $(crashes)"; adb logcat -d -b crash > "$out/crash.txt"
adb logcat -d | grep -iE "subtitle|SubRip|ExoPlayerImplInternal|PlaybackException" | tail -20 | while read -r l; do log "INFO log $l"; done
