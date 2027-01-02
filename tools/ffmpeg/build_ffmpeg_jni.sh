#!/bin/bash
# Rebuilds core-media/src/main/jniLibs/<abi>/libffmpegJNI.so: the audio-only FFmpeg decoder the player falls back to
# for AC3, E-AC3, DTS, TrueHD and other formats a phone cannot decode itself.
#
# Licence: FFmpeg is configured WITHOUT --enable-gpl and --enable-nonfree, so the library is LGPL-2.1-or-later. The
# JNI glue (ffmpeg_jni.cc) and the Java classes in core-media are AndroidX Media3, Apache-2.0. Anyone may rebuild or
# replace the .so with this script, which is what the LGPL asks of an app that ships the library.
#
# Usage: tools/ffmpeg/build_ffmpeg_jni.sh <android-ndk-dir> [work-dir]
# Needs git, make, cmake and ninja (or the CMake from the Android SDK). Takes about 10 minutes on 4 cores.
set -euo pipefail

NDK="${1:?Pass the Android NDK directory, e.g. \$ANDROID_HOME/ndk/27.2.12479018}"
WORK="${2:-$(mktemp -d)}"
REPO="$(cd "$(dirname "$0")/../.." && pwd)"
MEDIA3_TAG="1.11.2"      # Must match media3 in gradle/libs.versions.toml.
FFMPEG_BRANCH="release/6.0"  # The FFmpeg version Media3 recommends for its extension.
API=26                   # The app's minSdk.
ABIS=(armeabi-v7a arm64-v8a x86 x86_64)
DECODERS=(aac mp3 ac3 eac3 dca truehd mlp vorbis opus flac alac amrnb amrwb pcm_mulaw pcm_alaw)
HOST="linux-x86_64"
[[ "$(uname)" == "Darwin" ]] && HOST="darwin-x86_64"

mkdir -p "$WORK"
cd "$WORK"
[[ -d media ]] || git clone -q --depth 1 --branch "$MEDIA3_TAG" https://github.com/androidx/media.git media
[[ -d ffmpeg ]] || git clone -q --depth 1 --branch "$FFMPEG_BRANCH" https://github.com/FFmpeg/FFmpeg.git ffmpeg

MODULE="$WORK/module"
mkdir -p "$MODULE/jni"
cp media/libraries/decoder_ffmpeg/src/main/jni/* "$MODULE/jni/"
# Our one change to Media3's glue: mono and stereo TrueHD need their channel layout set, or FFmpeg rejects every frame.
patch -d "$MODULE/jni" -p6 < "$REPO/tools/ffmpeg/truehd_stereo.patch"
ln -sfn "$WORK/ffmpeg" "$MODULE/jni/ffmpeg"

# Builds the static FFmpeg libraries for all four ABIs (Media3's own script, unchanged).
bash "$MODULE/jni/build_ffmpeg.sh" "$MODULE" "$NDK" "$HOST" "$API" "${DECODERS[@]}"

for abi in "${ABIS[@]}"; do
    out="$WORK/cmake-$abi"
    cmake -S "$MODULE/jni" -B "$out" -G Ninja \
        -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" \
        -DANDROID_ABI="$abi" -DANDROID_PLATFORM="android-$API" -DCMAKE_BUILD_TYPE=Release \
        -DCMAKE_SHARED_LINKER_FLAGS="-Wl,-z,max-page-size=16384"
    cmake --build "$out"
    dest="$REPO/core-media/src/main/jniLibs/$abi"
    mkdir -p "$dest"
    "$NDK/toolchains/llvm/prebuilt/$HOST/bin/llvm-strip" --strip-unneeded -o "$dest/libffmpegJNI.so" \
        "$out/libffmpegJNI.so"
done
( cd "$WORK/ffmpeg" && echo "FFmpeg $(git rev-parse HEAD) ($FFMPEG_BRANCH), Media3 $MEDIA3_TAG with tools/ffmpeg/truehd_stereo.patch" ) \
    > "$REPO/core-media/FFMPEG_SOURCE.txt"
ls -l "$REPO"/core-media/src/main/jniLibs/*/libffmpegJNI.so
