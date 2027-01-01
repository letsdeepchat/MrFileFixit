# Retention upgrade (1.4.0, versionCode 25)

Mirror in Image Rotate, ZIP tools, an offline "Open with" viewer, and a video and music player. Everything runs
offline: the merged manifest still has no INTERNET permission, and no storage-wide permission is added.

## Architecture

| Module | What it holds | Sees |
| --- | --- | --- |
| `core-domain/archive`, `core-domain/viewer` | ZIP models, limits, zip-slip-safe paths; file kind detection | nothing Android |
| `core-processing/archive` | `Zip4jArchiveEngine` (list, create, extract into a SAF tree), bound in its own Hilt module | core-domain |
| `core-media` | Media3's FFmpeg extension Java classes, unchanged, plus our self-built `libffmpegJNI.so` | Media3 |
| `feature-files` | ZIP screen (More → ZIP tools) and the document/image viewer | core-ui, core-domain |
| `feature-player` | `PlayerActivity`, `PlaybackService` (MediaSessionService), video and music screens | core-media, Media3 |
| `app/viewer` | `ViewerActivity`, the VIEW entry point: routes media to the player, ZIP to ZIP tools, the rest to the viewer | all |

Office files (doc/docx, ppt/pptx, xls/xlsx) are shown by converting them to a PDF in the cache with the existing
converter, then drawing pages with `PdfRenderer`. The converted copy is deleted when the viewer closes.

## Size impact (R8 release build, measured)

| | Before (main) | After | Change |
| --- | --- | --- | --- |
| Universal APK, 4 ABIs | 91.1 MB | 99.2 MB | +8.1 MB |
| `classes.dex` (compressed in APK) | 3.72 MB | 4.60 MB | +0.88 MB |
| `libffmpegJNI.so`, arm64-v8a (stored, 16 KB aligned) | — | 1.72 MB | +1.72 MB |
| `libffmpegJNI.so`, armeabi-v7a / x86 / x86_64 | — | 1.59 / 1.82 / 1.84 MB | |

A phone installing from the Play bundle gets only its own ABI, so an arm64 phone's split grows by about 2.6 MB
(Play compresses the download further). Libraries: Media3 1.11.2 (exoplayer, session, ui, ui-compose, decoder) and
zip4j 2.12.0. LibVLC was not used: it adds about 25 MB per ABI and is LGPL with a much larger source obligation.

## Codecs

Video and most audio use the phone's hardware decoders through MediaCodec (H.264, HEVC, VP9, AV1 where the chip has
it; MP4, MKV, WebM, TS, AVI containers via Media3 extractors). Audio the phone cannot decode falls back to FFmpeg:
AAC, MP3, AC-3, E-AC-3, DTS (core), TrueHD/MLP, Vorbis, Opus, FLAC, ALAC, AMR-NB/WB, PCM mu-law/A-law. There is no
software video decoder, so an HEVC 10-bit or AV1 file on a chip without that decoder shows "This phone cannot
decode..." instead of crashing.

## LGPL obligations (FFmpeg)

The FFmpeg part is built from unmodified FFmpeg 6.0 (commit `573f2b81ebd97da81def2ba762e81b0328547004`) without
`--enable-gpl` or `--enable-nonfree`, so it is LGPL 2.1+ and the app may stay closed source if we:

1. Ship it as a separate shared library (`libffmpegJNI.so`), which a user could replace. Done.
2. Show the LGPL notice and say where the source is. Done: Settings → Open-source licences.
3. Provide the corresponding source. `tools/ffmpeg/build_ffmpeg_jni.sh` rebuilds the exact library; the licence
   notice makes a three-year written offer. Keeping a copy of the FFmpeg source tarball alongside each release is
   the safest way to honour it.
4. Not forbid reverse engineering for debugging the library in the app's terms. The privacy policy and terms do
   not, and should not start to.

## Patents (not legal advice)

AC-3 patents expired around 2017 and the DTS core patents have largely expired. E-AC-3 (Dolby Digital Plus) and
TrueHD may still be covered in some countries. The FFmpeg licence does not grant patent rights. Many free players
ship the same decoders; if this becomes a concern, drop `eac3` and `truehd` from the build script's decoder list and
rebuild.

## Play Console steps for the owner

- Foreground service declaration: App content → Foreground service permissions → "Media playback", with a short
  video of music playing with the screen off and the lock-screen controls.
- Data safety: unchanged (nothing is collected or sent).

## Self-audit scorecard

| Area | Score | Notes |
| --- | --- | --- |
| Feature completeness | 8/10 | Everything asked for is built. Missing: subtitle files loaded from outside the video, a thumbnail preview while scrubbing (the time is shown instead), spreadsheet viewing goes through PDF so wide sheets are split into pages |
| Codec compatibility | 8/10 | All listed audio formats via FFmpeg; video depends on the phone's hardware decoders |
| Play policy and scoped storage | 9/10 | No storage-wide, media or notification permissions; one `mediaPlayback` foreground service needs the Console declaration |
| APK size and memory | 8/10 | About +2.6 MB per device; PDF pages rendered one screen at a time, images sampled to 4096 px, ZIP streamed with zip-bomb limits |
| Crash safety | 7/10 | Revoked or missing files, damaged files and wrong passwords show messages; still needs device testing below |

Device tests still needed: MKV with DTS and TrueHD tracks; HEVC 10-bit on a low-end phone; music with the screen
off for 30 minutes and the lock-screen controls; "Open with" from Files, WhatsApp, Gmail and Chrome downloads; a
ZIP over 1 GB and an AES ZIP from WinRAR/7-Zip; rotation and split-screen in every new screen; Android 8 and
Android 15.
