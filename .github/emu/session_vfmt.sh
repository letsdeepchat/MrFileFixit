#!/usr/bin/env bash
source "$(dirname "$0")/lib.sh"
start_app
for f in v01_eac3_ac3_dts.mkv:video/x-matroska v02_eac3_ac3.mp4:video/mp4 v03_hevc10.mp4:video/mp4 v04_av1.mkv:video/x-matroska v05_vp9.webm:video/webm v06_mpeg4.avi:video/avi v07_h264.flv:video/x-flv v08_h264.ts:video/mp2t v09_truehd.mkv:video/x-matroska; do
  plays "${f%%:*}" "${f#*:}"; raw "${f:0:3}"
done
log "crashes: $(crashes)"; adb logcat -d -b crash > "$out/crash.txt"
