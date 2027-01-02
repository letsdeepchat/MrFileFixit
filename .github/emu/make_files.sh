#!/usr/bin/env bash
# Temporary: media files for the player, codec and trim checks.
set -euo pipefail
m="$1/media"; mkdir -p "$m"
ff() { ffmpeg -hide_banner -loglevel error -y "$@"; }
# A rising tone with a loudness that changes, so waveforms and seeks can be told apart.
s() { ff -f lavfi -i "aevalsrc=exprs=(0.1+0.8*mod(t/20\,1))*sin(2*PI*440*t):s=48000:d=60" "$@"; }
s -c:a aac -f adts "$m/a01_tone.aac"; s -c:a libmp3lame -metadata title="MP3 tone" -metadata artist="Some artist" "$m/a02_tone.mp3"
s -c:a flac "$m/a03_tone.flac"; s -c:a flac -sample_fmt s32 -ar 96000 "$m/a04_hires.flac"; s -c:a pcm_s24le "$m/a05_tone.wav"
s -c:a aac "$m/a06_tone.m4a"; s -c:a alac "$m/a07_alac.m4a"; s -c:a libopus "$m/a08_tone.opus"; s -c:a libvorbis "$m/a09_tone.ogg"
s -ac 6 -c:a ac3 "$m/a10_tone.ac3"; s -ac 6 -c:a eac3 "$m/a11_tone.eac3"
V="-f lavfi -i testsrc2=size=1280x720:rate=30:duration=40"
A="-f lavfi -i sine=frequency=440:sample_rate=48000:duration=40"
A2="-f lavfi -i sine=frequency=660:sample_rate=48000:duration=40"
A3="-f lavfi -i sine=frequency=880:sample_rate=48000:duration=40"
L="-metadata:s:a:0 language=eng -metadata:s:a:1 language=hin -metadata:s:a:2 language=tam"
H="-c:v libx264 -preset veryfast -g 150 -pix_fmt yuv420p"
ff $V $A $A2 $A3 -map 0 -map 1 -map 2 -map 3 $H -ac 6 -c:a:0 eac3 -c:a:1 ac3 -c:a:2 dca -strict -2 $L "$m/v01_eac3_ac3_dts.mkv"
ff $V $A $A2 -map 0 -map 1 -map 2 $H -ac 6 -c:a:0 eac3 -c:a:1 ac3 -metadata:s:a:0 language=eng -metadata:s:a:1 language=hin "$m/v02_eac3_ac3.mp4"
ff $V $A -c:v libx265 -preset ultrafast -pix_fmt yuv420p10le -tag:v hvc1 -x265-params log-level=error -c:a aac "$m/v03_hevc10.mp4"
ff $V $A -c:v libsvtav1 -preset 12 -c:a libopus "$m/v04_av1.mkv" 2> /dev/null || ff $V $A -c:v libaom-av1 -cpu-used 8 -row-mt 1 -c:a libopus "$m/v04_av1.mkv"
ff $V $A -c:v libvpx-vp9 -deadline realtime -cpu-used 8 -b:v 2M -c:a libopus "$m/v05_vp9.webm"
ff $V $A -c:v mpeg4 -q:v 5 -ac 2 -c:a ac3 "$m/v06_mpeg4.avi"
ff $V -f lavfi -i sine=frequency=440:sample_rate=44100:duration=40 $H -c:a aac "$m/v07_h264.flv"
ff $V $A $H -ac 6 -c:a eac3 "$m/v08_h264.ts"
ff $V $A $H -ac 2 -c:a truehd -strict -2 "$m/v09_truehd.mkv"
ff $V $A $H -c:a aac "$m/v10_plain.mp4"
s -c:a pcm_s16le "$m/a12_wav16.wav"; ff $V $A $H -ac 6 -c:a truehd -strict -2 "$m/v11_truehd51.mkv"
ls -la "$m"
