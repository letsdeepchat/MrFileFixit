#!/usr/bin/env bash
# Temporary scripted emulator regression check (Home, sponsor preview, players, File Manager, "Open with").
# Never stops on a failed step.
set -uo pipefail
apk="$1"; files="$2"; out="$3"
here="$(cd "$(dirname "$0")" && pwd)"
pkg=com.mrfilefixit.app.debug
main="$pkg/com.mrfilefixit.app.MainActivity"
mkdir -p "$out"; : > "$out/results.txt"
n=0
log() { echo "$*" | tee -a "$out/results.txt"; }
raw_dump() { adb shell rm -f /sdcard/ui.xml; adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1; adb shell cat /sdcard/ui.xml > /tmp/ui.xml 2> /dev/null; }
dump() {
  raw_dump
  for _ in 1 2 3; do
    grep -q "isn.t responding" /tmp/ui.xml 2> /dev/null || return 0
    local xy; xy=$(python3 -I "$here/find.py" /tmp/ui.xml text '^Wait$') && adb shell input tap $xy
    sleep 2; raw_dump
  done
}
shot() { n=$((n + 1)); local name; name=$(printf '%03d_%s' "$n" "$1"); adb exec-out screencap -p > "$out/$name.png" 2> /dev/null; dump; cp /tmp/ui.xml "$out/$name.xml" 2> /dev/null; }
where() { python3 -I "$here/find.py" /tmp/ui.xml "$1" "$2" ${4:-}; }
find_node() { local tries="${3:-8}" xy; for ((i = 0; i < tries; i++)); do dump; xy=$(where "$1" "$2" "" ${4:-}) && { echo "$xy"; return 0; }; sleep 1; done; return 1; }
tap() { local xy; xy=$(find_node "$@") || { log "  miss: $1 '$2' not on screen"; return 1; }; adb shell input tap $xy; sleep 2; return 0; }
tap_scroll() {
  for _ in 1 2 3 4 5 6; do
    if xy=$(find_node "$1" "$2" 2); then adb shell input tap $xy; sleep 2; return 0; fi
    adb shell input swipe $(X 50) $(Y 75) $(X 50) $(Y 30) 400; sleep 1
  done
  log "  miss: $1 '$2' not found after scrolling"; return 1
}
# Position (ms) and speed of the app's media session.
state() { adb shell dumpsys media_session | awk -v p="$pkg" '/package=/{ours=index($0,p)>0} ours' | grep -m1 -oE 'state=PlaybackState \{state=[A-Z_]+\([0-9]+\), position=[0-9]+, buffered position=[0-9]+, speed=[0-9.]+'; }
pos() { state | grep -oE 'position=[0-9]+' | head -n1 | cut -d= -f2; }
speed() { state | grep -oE 'speed=[0-9.]+' | cut -d= -f2; }
crashes() { adb logcat -d -b crash | grep -c "$pkg" || true; }
pick() {
  local folder="$1" file="$2"; sleep 3
  local start="^${file:0:10}"
  if ! find_node text "$start" 3 > /dev/null; then
    tap desc '^Show roots$' 4 || true; tap text '^Downloads?$' 4 || true; tap text "^${folder}$" 4 || true
  fi
  tap_scroll text "$start" && return 0
  tap desc '^Search$' 3 && { adb shell input text "${file%.*}"; adb shell input keyevent KEYCODE_ENTER; sleep 3; }
  tap_scroll text "$start"
}
to_more() {
  adb shell am start -n "$main" > /dev/null; sleep 3
  for _ in 1 2 3 4; do dump; where id nav_more > /dev/null && break; adb shell input keyevent KEYCODE_BACK; sleep 1; done
  tap id nav_more
}
read -r W H <<< "$(adb shell wm size | grep -oE '[0-9]+x[0-9]+' | tail -n1 | tr x ' ')"
X() { echo $(($1 * W / 100)); }
Y() { echo $(($1 * H / 100)); }
log "=== emulator session, screen ${W}x${H}"
adb shell settings put global hide_error_dialogs 1
adb shell settings put secure immersive_mode_confirmations confirmed
for a in window_animation_scale transition_animation_scale animator_duration_scale; do adb shell settings put global $a 1; done
sleep 20
adb install -r "$apk" > /dev/null && log "PASS install" || log "FAIL install"
adb push "$files/media" /sdcard/Download/ > /dev/null
adb shell content call --method scan_volume --uri content://media --arg external_primary > /dev/null 2>&1
sleep 5; adb logcat -c

long_press() { local xy; xy=$(find_node "$@") || { log "  miss: $1 '$2' not on screen"; return 1; }; adb shell input swipe $xy $xy 900; sleep 2; }
# Player controls hide after a few seconds; bring them back before tapping one.
controls() { dump; where desc '^More options$' > /dev/null || { adb shell input tap $(X 50) $(Y 45); sleep 1; }; }
media_id() { adb shell content query --uri content://media/external/file --projection _id --where "_display_name=\'$1\'" | grep -oE '_id=[0-9]+' | head -n1 | cut -d= -f2; }
open_ext() {
  local file="$1" mime="$2" id; id=$(media_id "$file")
  [ -z "$id" ] && { log "FAIL open with $file: not in MediaStore"; return 1; }
  adb shell am start -a android.intent.action.VIEW -d "content://media/external/file/$id" -t "$mime" -p "$pkg" \
    --grant-read-uri-permission > /dev/null 2>&1
  sleep 5
}
has() { grep -qE "$1" /tmp/ui.xml; }

# 1. Launch screen and the new Home
adb shell am start -n "$main" > /dev/null
sleep 0.5; adb exec-out screencap -p > "$out/000_splash.png"
sleep 4
tap id walkthrough_skip 10 && log "INFO walkthrough skipped" || true
shot home_light
has 'home_files' && log "PASS Home shows the File Manager card" || log "FAIL Home File Manager card"
for t in home_video home_music home_viewer home_zip home_resume home_exam; do has "$t" || find_node id "$t" 1 > /dev/null || true; done
adb shell input swipe $(X 50) $(Y 75) $(X 50) $(Y 35) 400; sleep 1; shot home_light_tools
has 'home_exam|home_resume' && log "PASS Home tools grid" || log "FAIL Home tools grid"
nav=$(grep -oE 'nav_(home|scan|image|pdf|more)' /tmp/ui.xml | sort -u | wc -l); log "INFO bottom tabs found: $nav"

# 2. Sponsor preview, light then dark (it closes itself after 6 s, so Back right after the first look)
for mode in light dark; do
  [ "$mode" = dark ] && { adb shell cmd uimode night yes; sleep 3; }
  to_more
  tap_scroll id more_support && tap_scroll id support_become_sponsor && tap_scroll id sponsor_preview_button
  sleep 0.8; adb exec-out screencap -p > "$out/sponsor_preview_${mode}.png"
  adb shell input keyevent KEYCODE_BACK; sleep 1.5; dump
  where id sponsor_preview_button > /dev/null && log "PASS back closes only the preview ($mode)" || log "FAIL back did not return ($mode)"
  tap_scroll id sponsor_preview_button; sleep 1; dump
  grep -q 'Lokira' /tmp/ui.xml && log "PASS sponsor preview shows Lokira Labs ($mode)" || log "INFO sponsor text not in the UI dump ($mode); see the screenshot"
  sleep 6; dump
  where id sponsor_preview_button > /dev/null && log "PASS preview closes itself ($mode)" || log "FAIL preview auto close ($mode)"
done
adb shell am start -n "$main" > /dev/null; sleep 2
for _ in 1 2 3; do adb shell input keyevent KEYCODE_BACK; sleep 0.5; done
adb shell am start -n "$main" > /dev/null; sleep 3; tap id nav_home 3; shot home_dark
adb shell cmd uimode night no; sleep 2
adb shell am force-stop "$pkg"

# 3. "Open with" from another app (no storage access granted yet)
open_ext a01_tone.aac audio/aac; shot ext_aac
p0=$(pos); tap desc '^Forward 10 seconds$' 3; sleep 1; p1=$(pos)
if [ -n "$p0" ] && [ -n "$p1" ] && [ "$p1" -gt "$p0" ]; then log "PASS open with .aac plays and +10 s goes forward ($p0 -> $p1)"; else log "FAIL open with .aac ($p0 -> $p1)"; fi
adb shell am force-stop "$pkg"
open_ext a02_tone.wav audio/wav; shot ext_wav
p0=$(pos); tap desc '^Forward 10 seconds$' 3; sleep 1; p1=$(pos)
if [ -n "$p0" ] && [ -n "$p1" ] && [ "$p1" -gt "$p0" ]; then log "PASS open with .wav plays and +10 s goes forward ($p0 -> $p1)"; else log "FAIL open with .wav ($p0 -> $p1)"; fi
adb shell am force-stop "$pkg"
open_ext a03_tone.mp3 audio/mpeg; sleep 1
state | grep -q PLAYING && log "PASS open with .mp3 plays" || log "FAIL open with .mp3: $(state)"
adb shell am force-stop "$pkg"
open_ext v01_two_audio.mp4 video/mp4; shot ext_mp4
state | grep -q PLAYING && log "PASS open with .mp4 plays" || log "FAIL open with .mp4: $(state)"
adb shell am force-stop "$pkg"
open_ext v02_matroska.mkv video/x-matroska; shot ext_mkv
state | grep -q PLAYING && log "PASS open with .mkv plays" || log "FAIL open with .mkv: $(state)"
adb shell am force-stop "$pkg"
open_ext e01_bundle.zip application/zip; shot ext_zip
has 'a03_tone' && log "PASS open with .zip lists the entries" || log "FAIL open with .zip"
adb shell am force-stop "$pkg"
open_ext d01_sample.pdf application/pdf; sleep 2; shot ext_pdf
has 'd01_sample|PDF' && log "PASS open with .pdf shows the viewer" || log "FAIL open with .pdf"
adb shell am force-stop "$pkg"

# 4. Audio seek and speed on AAC, WAV and MP3 (in-app picker)
check_audio() {
  local file="$1" label="$2"
  to_more; tap_scroll id more_player || return
  pick media "$file" || { log "FAIL $label: could not pick"; return; }
  sleep 4; shot "audio_${label}"
  local p0 p2 p3 s
  p0=$(pos); tap desc '^Forward 10 seconds$' 3; sleep 1
  tap desc '^Forward 10 seconds$' 3; sleep 1; p2=$(pos)
  if [ -n "$p0" ] && [ -n "$p2" ] && [ "$p2" -ge $((p0 + 15000)) ]; then log "PASS $label +10 s goes forward"; else log "FAIL $label +10 s ($p0 -> $p2)"; fi
  tap desc '^Back 10 seconds$' 3; sleep 1; p3=$(pos)
  if [ -n "$p3" ] && [ "$p3" -lt "$p2" ] && [ "$p3" -ge $((p2 - 12000)) ]; then log "PASS $label -10 s goes back ($p2 -> $p3)"; else log "FAIL $label -10 s ($p2 -> $p3)"; fi
  tap text '^Speed ' 3; tap text '^2x$' 3; tap text '^Close$' 2
  s=$(speed); [ "$s" = "2.0" ] && log "PASS $label speed 2x applied" || log "FAIL $label speed after 2x: $s"
  tap desc '^Forward 10 seconds$' 3; sleep 1
  s=$(speed); [ "$s" = "2.0" ] && log "PASS $label speed kept after seek" || log "FAIL $label speed after seek: $s"
  tap text '^Speed ' 3; tap text '^3x$' 3 last; shot "audio_${label}_speed3"; tap text '^Close$' 2
  s=$(speed); [ "$s" = "3.0" ] && log "PASS $label speed 3x" || log "FAIL $label speed 3x: $s ($(state))"
  tap text '^Speed ' 3; tap text '^Reset$' 2; tap text '^Close$' 2
  adb shell input keyevent KEYCODE_BACK; sleep 1
}
check_audio a01_tone.aac aac
check_audio a02_tone.wav wav
check_audio a03_tone.mp3 mp3

# 5. Music extras
to_more; tap_scroll id more_player; pick media a03_tone.mp3; sleep 3
tap desc '^Equalizer$' 3 && { shot eq_dialog; tap text '^Close$' 2; }
tap desc '^Sleep timer$' 3 && tap text '^15 minutes$' 2
tap desc '^Sleep timer$' 3 && { shot sleep_set; has 'Pauses in' && log "PASS sleep timer counts down" || log "FAIL sleep timer"; tap text '^Off$' 2; }
tap desc '^Queue$' 3 && { shot queue; tap text '^Close$' 2; }
tap desc '^Media info$' 3 && { shot media_info; has 'Sample rate' && log "PASS media info shows audio details" || log "FAIL media info"; tap text '^Close$' 2; }
adb shell am force-stop "$pkg"

# 6. Video player
to_more; tap_scroll id more_player; pick media v01_two_audio.mp4; sleep 5
controls; shot video_controls
controls; tap desc '^Speed ' 3; tap text '^0.25x$' 2; tap text '^Close$' 2
s=$(speed); [ "$s" = "0.25" ] && log "PASS video speed 0.25x" || log "FAIL video speed 0.25x: $s"
controls; tap desc '^Speed ' 3; tap text '^4x$' 2 last; tap text '^Close$' 2
s=$(speed); [ "$s" = "4.0" ] && log "PASS video speed 4x" || log "FAIL video speed 4x: $s"
controls; tap desc '^Speed ' 3; tap text '^1x$' 2; tap text '^Close$' 2
for i in 1 2 3 4; do controls; tap desc 'Fit to screen|Stretch|Zoom and crop|100%' 2; sleep 0.3; shot "video_aspect_$i"; done
controls; tap desc '^More options$' 3 && { shot video_menu; has 'Media info' && log "PASS video ⋮ menu" || log "FAIL video menu"; adb shell input keyevent KEYCODE_BACK; sleep 1; }
controls; tap desc '^Audio track$' 3 && { shot video_audio_tracks; tap text 'Hindi|hin' 2 || adb shell input keyevent KEYCODE_BACK; }
controls; tap desc '^Subtitles$' 3 && tap text '^Load subtitle file$' 2 && pick media v01_two_audio.srt && { sleep 3; shot video_subtitle; has 'External subtitle works' && log "PASS external subtitle shows" || log "INFO subtitle text not in UI tree"; }
controls; tap desc '^Screenshot$' 3 && sleep 3
adb shell content query --uri content://media/external/images/media --projection _display_name:relative_path | grep -i 'Mr File Fixit' > /dev/null && log "PASS screenshot in Pictures/Mr File Fixit" || log "FAIL screenshot not in MediaStore"
controls; tap desc '^Lock the screen$' 3 && { shot video_locked; adb shell input tap $(X 50) $(Y 50); sleep 0.5; tap desc '^Unlock' 3; }
dump; where desc '^Lock the screen$' > /dev/null && log "PASS lock and unlock" || log "INFO unlock not confirmed"
adb shell input keyevent KEYCODE_MEDIA_PLAY; sleep 1
controls; tap desc '^Play as audio$' 3 && { sleep 2; shot video_as_audio; }
adb shell input keyevent KEYCODE_HOME; sleep 4
st=$(state); echo "$st" | grep -q 'PLAYING' && log "PASS play as audio keeps playing in the background" || log "FAIL play as audio background: $st"
adb shell am force-stop "$pkg"

# 7. File Manager (All files access turned on as a user would in Settings)
adb shell am start -n "$main" > /dev/null; sleep 3; tap id nav_home 3
tap id home_files 3; sleep 2; shot files_no_access
has 'files_access' && log "PASS File Manager asks for All files access first" || log "INFO access screen not shown"
adb shell appops set "$pkg" MANAGE_EXTERNAL_STORAGE allow; sleep 1
adb shell am force-stop "$pkg"; adb shell am start -n "$main" > /dev/null; sleep 3; tap id nav_home 3
tap id home_files 3; sleep 4; shot files_home
has 'files_storage' && log "PASS File Manager home with storage" || log "FAIL File Manager home"
adb shell input swipe $(X 50) $(Y 75) $(X 50) $(Y 35) 400; sleep 2; shot files_home_b
tap id files_cat_audio 3 && { sleep 3; shot files_audio; has 'a01_tone' && log "PASS Audio category lists the test songs" || log "FAIL Audio category"; adb shell input keyevent KEYCODE_BACK; sleep 1; }
adb shell input swipe $(X 50) $(Y 35) $(X 50) $(Y 75) 400; sleep 1
tap text '^Internal storage$' 3 && tap_scroll text '^Download$' && tap_scroll text '^media$' && { sleep 2; shot files_folder; }
has 'a03_tone' && log "PASS browsing Internal storage > Download > media" || log "FAIL folder browse"
# Compress to ZIP
long_press text '^a03_tone.mp3$' && { shot files_selected; tap id files_selection_more 3 && tap text '^Compress to ZIP$' 3 && { shot files_zip_name; tap text '^OK$' 3; sleep 4; }; }
zipf=$(adb shell ls /sdcard/Download/media/ | grep -E '^a03_tone.*\.zip' | head -n1 | tr -d '\r')
[ -n "$zipf" ] && log "PASS Compress to ZIP made $zipf" || log "FAIL Compress to ZIP"
# Extract here
[ -n "$zipf" ] && long_press text "^${zipf}$" && tap id files_selection_more 3 && tap text '^Extract here$' 3 && sleep 4
adb shell ls /sdcard/Download/media/ | tr -d '\r' | grep -qE '^a03_tone( \([0-9]+\))?$' && log "PASS Extract here made a folder" || log "FAIL Extract here ($(adb shell ls /sdcard/Download/media/ | tr '\n' ' '))"
shot files_after_zip
# Copy to Download and paste
long_press text '^a01_tone.aac$' && tap id files_copy 3 && { tap text '^Download$' 3; sleep 2; shot files_paste_bar; tap id files_paste 3; sleep 3; }
adb shell ls /sdcard/Download/ | tr -d '\r' | grep -qx 'a01_tone.aac' && log "PASS copy and paste" || log "FAIL copy and paste"
# New folder
tap id files_menu 3 && tap text '^New folder$' 3 && { tap text '^Name$' 2; adb shell input text TestFolder; tap text '^OK$' 3; sleep 2; }
adb shell ls /sdcard/Download/ | tr -d '\r' | grep -qx 'TestFolder' && log "PASS new folder" || log "FAIL new folder"
# Delete the pasted copy
long_press text '^a01_tone.aac$' && tap id files_delete 3 && tap text '^Delete$' 3 last && sleep 2
adb shell ls /sdcard/Download/ | tr -d '\r' | grep -qx 'a01_tone.aac' && log "FAIL delete" || log "PASS delete"
shot files_download
# Safe Folder
tap text '^Internal storage$' 3; adb shell input keyevent KEYCODE_BACK; sleep 2
tap_scroll id files_safe && { sleep 2; shot safe_setup; tap id files_pin 2; adb shell input text 1234; tap id files_pin_confirm 2; adb shell input text 1234; adb shell input keyevent KEYCODE_BACK; sleep 1; tap id files_safe_create 3; sleep 2; shot safe_open; }
has 'files_safe_lock|Move private files' && log "PASS Safe Folder set up with a PIN" || log "FAIL Safe Folder setup"
adb shell cmd uimode night yes; sleep 3
adb shell am force-stop "$pkg"; adb shell am start -n "$main" > /dev/null; sleep 3; tap id nav_home 3; tap id home_files 3; sleep 3; shot files_home_dark
adb shell cmd uimode night no; sleep 2

# 8. Video and music libraries from Home
adb shell am force-stop "$pkg"; adb shell am start -n "$main" > /dev/null; sleep 3; tap id nav_home 3
tap_scroll id home_video && { sleep 3; shot library_videos; has 'v01_two_audio|Folders' && log "PASS video library" || log "FAIL video library"; tap text '^Folders$' 2 && shot library_folders; adb shell input keyevent KEYCODE_BACK; sleep 1; }
tap_scroll id home_music && { sleep 3; shot library_music; { tap text '^media$' 2 || true; has 'a01_tone|a03_tone'; } && log "PASS music library lists songs" || log "FAIL music library"; }

adb shell am start -n "$main" > /dev/null; sleep 2
log "crashes in log: $(crashes)"
adb logcat -d -b crash > "$out/crash.txt"
adb logcat -d | grep -E "mrfilefixit|ExoPlayer|MediaCodec|AndroidRuntime" | tail -300 > "$out/player_log.txt"
