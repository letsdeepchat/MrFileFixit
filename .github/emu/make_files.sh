#!/usr/bin/env bash
# Builds the media, document and archive files the emulator session opens.
set -euo pipefail
out="$1"
mkdir -p "$out/media" "$out/docs"
m="$out/media"
ff() { ffmpeg -hide_banner -loglevel error -y "$@"; }
V="-f lavfi -i testsrc2=size=1280x720:rate=30:duration=30"
A="-f lavfi -i sine=frequency=440:sample_rate=48000:duration=30"
A2="-f lavfi -i sine=frequency=660:sample_rate=48000:duration=30"
printf '1\n00:00:01,000 --> 00:00:08,000\nHello subtitle one\n' > /tmp/s.srt
ff $V $A -c:v libx264 -pix_fmt yuv420p -c:a aac -metadata title="H264 AAC test" "$m/v01_h264_aac.mp4"
ff $V $A $A2 -i /tmp/s.srt -map 0:v -map 1:a -map 2:a -map 3:s -c:v libx265 -preset ultrafast -x265-params log-level=error -pix_fmt yuv420p -c:a:0 ac3 -c:a:1 eac3 -c:s srt \
  -metadata:s:a:0 language=eng -metadata:s:a:1 language=hin "$m/v02_hevc_ac3_eac3_sub.mkv"
ff $V $A -c:v libvpx-vp9 -b:v 1M -deadline realtime -cpu-used 8 -c:a libopus "$m/v03_vp9_opus.webm"
ff $V $A -map 0:v -map 1:a -c:v libx264 -pix_fmt yuv420p -c:a dca -strict -2 "$m/v04_h264_dts.mkv"
ff $V $A -map 0:v -map 1:a -c:v libx264 -pix_fmt yuv420p -c:a truehd -strict -2 "$m/v05_h264_truehd.mkv"
ff -f lavfi -i sine=frequency=440:sample_rate=48000:duration=120 -c:a libmp3lame -b:a 192k -metadata title="Test Song" -metadata artist="Mr File Fixit" "$m/a01_song.mp3"
ff $A -c:a flac "$m/a02_flac.flac"
ff $A -c:a libopus "$m/a03_opus.opus"
ff $A -c:a ac3 "$m/a04_ac3.ac3"
ff $A -c:a aac "$m/a05_aac.m4a"
ff $A -c:a libvorbis "$m/a06_vorbis.ogg"
ff $A "$m/a07_wav.wav"
python3 - "$out/docs" <<'PY'
import sys, zipfile
from reportlab.pdfgen import canvas
from docx import Document
from pptx import Presentation
from openpyxl import Workbook
from PIL import Image, ImageDraw
d = sys.argv[1]
c = canvas.Canvas(f"{d}/d01_sample.pdf")
for i in range(1, 6):
    c.setFont("Helvetica", 28); c.drawString(72, 700, f"PDF page {i} of 5"); c.showPage()
c.save()
doc = Document(); doc.add_heading("Word test", 0)
for i in range(15): doc.add_paragraph(f"Paragraph {i + 1} of the Word test file.")
doc.save(f"{d}/d02_word.docx")
p = Presentation()
for i in range(3):
    s = p.slides.add_slide(p.slide_layouts[1]); s.shapes.title.text = f"Slide {i + 1}"; s.placeholders[1].text = "PowerPoint test"
p.save(f"{d}/d03_slides.pptx")
wb = Workbook(); ws = wb.active
for r in range(1, 21): ws.append([r, f"Item {r}", r * 10])
wb.save(f"{d}/d04_sheet.xlsx")
open(f"{d}/d05_notes.txt", "w").write("Plain text test\n" + "\n".join(f"Line {i}" for i in range(1, 40)))
img = Image.new("RGB", (1600, 1000), "white"); dr = ImageDraw.Draw(img)
dr.rectangle([50, 50, 700, 500], fill="red"); dr.ellipse([900, 300, 1500, 900], fill="blue"); dr.text((60, 60), "LEFT TOP", fill="black")
img.save(f"{d}/d06_photo.jpg", quality=90)
with zipfile.ZipFile(f"{d}/d07_archive.zip", "w", zipfile.ZIP_DEFLATED) as z:
    z.write(f"{d}/d01_sample.pdf", "docs/sample.pdf"); z.write(f"{d}/d06_photo.jpg", "photo.jpg"); z.writestr("readme.txt", "zip test")
PY
