#!/usr/bin/env bash
# Temporary: the media files for the player check (ADTS AAC, WAV, MP3, an MP4 with two audio tracks, a subtitle file).
set -euo pipefail
m="$1/media"; mkdir -p "$m"
ff() { ffmpeg -hide_banner -loglevel error -y "$@"; }
S="-f lavfi -i sine=frequency=440:sample_rate=44100:duration=120"
ff $S -c:a aac -b:a 128k -f adts "$m/a01_tone.aac"
ff $S -c:a pcm_s16le "$m/a02_tone.wav"
ff $S -c:a libmp3lame -b:a 192k -metadata title="MP3 tone" "$m/a03_tone.mp3"
V="-f lavfi -i testsrc2=size=1280x720:rate=30:duration=60"
A="-f lavfi -i sine=frequency=440:sample_rate=48000:duration=60"
A2="-f lavfi -i sine=frequency=660:sample_rate=48000:duration=60"
ff $V $A $A2 -map 0:v -map 1:a -map 2:a -c:v libx264 -pix_fmt yuv420p -c:a aac \
  -metadata:s:a:0 language=eng -metadata:s:a:1 language=hin "$m/v01_two_audio.mp4"
printf '1\n00:00:00,500 --> 00:00:50,000\nExternal subtitle works\n' > "$m/v01_two_audio.srt"
ls -la "$m"
