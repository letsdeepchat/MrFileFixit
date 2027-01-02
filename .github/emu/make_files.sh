#!/usr/bin/env bash
# Temporary: the media files for the player check (ADTS AAC, WAV, MP3, an MP4 with two audio tracks, a subtitle file).
set -euo pipefail
m="$1/media"; mkdir -p "$m"
ff() { ffmpeg -hide_banner -loglevel error -y "$@"; }
S="-f lavfi -i sine=frequency=440:sample_rate=44100:duration=120"
ff $S -c:a aac -b:a 128k -f adts "$m/a01_tone.aac"
ff $S -c:a pcm_s16le "$m/a02_tone.wav"
ff $S -c:a libmp3lame -b:a 192k -metadata title="MP3 tone" "$m/a03_tone.mp3"
V="-f lavfi -i testsrc2=size=1280x720:rate=30:duration=180"
A="-f lavfi -i sine=frequency=440:sample_rate=48000:duration=180"
A2="-f lavfi -i sine=frequency=660:sample_rate=48000:duration=180"
ff $V $A $A2 -map 0:v -map 1:a -map 2:a -c:v libx264 -pix_fmt yuv420p -c:a aac \
  -metadata:s:a:0 language=eng -metadata:s:a:1 language=hin "$m/v01_two_audio.mp4"
printf '1\n00:00:00,500 --> 00:03:00,000\nExternal subtitle works\n' > "$m/v01_two_audio.srt"
# External "Open with" checks: MKV, ZIP and PDF as well.
ff -i "$m/v01_two_audio.mp4" -map 0 -c copy "$m/v02_matroska.mkv"
cp "$m/v01_two_audio.srt" "$m/s01_external.srt"
printf '1\n00:00:00,500 --> 00:02:59,000\nEmbedded subtitle works\n' > /tmp/emb.srt
ff -i "$m/v01_two_audio.mp4" -i /tmp/emb.srt -map 0:v -map 0:a:0 -map 1 -c copy -c:s srt -metadata:s:s:0 language=eng "$m/v03_embedded.mkv"
(cd "$m" && zip -q e01_bundle.zip a03_tone.mp3 v01_two_audio.srt)
python3 - "$m/d01_sample.pdf" <<'PY'
import sys
objs = [b"<< /Type /Catalog /Pages 2 0 R >>", b"<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
        b"<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Contents 4 0 R /Resources << /Font << /F1 5 0 R >> >> >>",
        None, b"<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>"]
text = b"BT /F1 36 Tf 72 700 Td (PDF opens in the viewer) Tj ET"
objs[3] = b"<< /Length %d >>\nstream\n" % len(text) + text + b"\nendstream"
out = bytearray(b"%PDF-1.4\n"); offs = []
for i, o in enumerate(objs, 1):
    offs.append(len(out)); out += b"%d 0 obj\n" % i + o + b"\nendobj\n"
x = len(out); out += b"xref\n0 %d\n0000000000 65535 f \n" % (len(objs) + 1)
for o in offs: out += b"%010d 00000 n \n" % o
out += b"trailer\n<< /Size %d /Root 1 0 R >>\nstartxref\n%d\n%%%%EOF\n" % (len(objs) + 1, x)
open(sys.argv[1], "wb").write(out)
PY
ls -la "$m"
