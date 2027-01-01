plugins {
    alias(libs.plugins.mff.android.library)
}

/**
 * The FFmpeg audio decoder for the player: AndroidX Media3's FFmpeg extension (Apache-2.0 Java, copied unchanged from
 * Media3 1.11.2) and the prebuilt libffmpegJNI.so in src/main/jniLibs, built by
 * tools/ffmpeg/build_ffmpeg_jni.sh from FFmpeg 6.0 without GPL or non-free parts (LGPL-2.1). Media3's
 * DefaultRenderersFactory finds FfmpegAudioRenderer by reflection, so no app code refers to it directly.
 */
android {
    namespace = "com.mrfilefixit.core.media"
    defaultConfig {
        consumerProguardFiles("consumer-rules.pro")
    }
}

dependencies {
    api(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.decoder)
    implementation(libs.androidx.annotation)
    compileOnly(libs.checker.qual)
}
