#!/usr/bin/env bash
source "$(dirname "$0")/lib.sh"
start_app
trace() { echo "##### $1" >> "$out/crash.txt"; adb logcat -d -v brief | grep -vE 'uiautomator|AndroidRuntime.*(START|VM exit)' | grep -iE 'exo|ffmpeg|PlaybackException|^.\/[^(]*\(.*\): *(Caused by|at androidx|at android.media)|MediaCodec|AudioTrack|AudioSink|hevc|Ccodec|ReflectedParam' | head -n "$2" | cut -c1-260 >> "$out/crash.txt"; }
: > "$out/crash.txt"
plays a05_tone.wav audio/wav; trace wav24 90
plays a12_wav16.wav audio/wav; trace wav16 20

plays v09_truehd.mkv video/x-matroska; trace truehd 110
for i in 1 2 3; do sleep 2; log "INFO truehd $(state)"; done
plays v11_truehd51.mkv video/x-matroska; trace truehd51 60
adb shell dumpsys media.player | grep -A60 'hevc' | head -n 70 >> "$out/crash.txt"
seeks truehd51; plays v09_truehd.mkv video/x-matroska; seeks truehd; plays a05_tone.wav audio/wav; seeks "wav 24-bit"; log "crashes: $(crashes)"
