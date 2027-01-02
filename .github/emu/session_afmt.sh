#!/usr/bin/env bash
source "$(dirname "$0")/lib.sh"
start_app
# Every format: plays and seeks
plays a03_tone.flac audio/flac; seeks flac; plays a04_hires.flac audio/flac; seeks "flac 24/96"; plays a05_tone.wav audio/wav; seeks "wav 24-bit"
plays a06_tone.m4a audio/mp4; plays a07_alac.m4a audio/mp4; seeks alac; plays a08_tone.opus audio/ogg; seeks opus; plays a09_tone.ogg audio/ogg; seeks vorbis
plays a10_tone.ac3 audio/ac3; seeks ac3; raw ac3; plays a11_tone.eac3 audio/eac3; seeks eac3; plays a01_tone.aac audio/aac; seeks aac
# Closing from the bar
adb shell input keyevent KEYCODE_BACK; sleep 1; home; tap id mini_close 4; sleep 1; adb shell dumpsys media_session | grep -q "package=$pkg" && log "FAIL close leaves the session" || log "PASS close ends the session"
log "crashes: $(crashes)"; adb logcat -d -b crash > "$out/crash.txt"
