plugins {
    alias(libs.plugins.mff.android.feature)
}

// The offline video and music player: Media3 ExoPlayer with the FFmpeg audio decoder from core-media, a Compose UI
// with gestures, and a MediaSessionService for music in the background with lock-screen and notification controls.
android {
    namespace = "com.mrfilefixit.feature.player"
}

dependencies {
    implementation(projects.coreMedia)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.session)
    implementation(libs.androidx.media3.ui.compose)
    // Only its SubtitleView, which draws styled subtitles (SRT, SSA/ASS, PGS, VobSub, WebVTT) over the video.
    implementation(libs.androidx.media3.ui)
    // The trim tool: cuts videos and songs on the phone, copying the stream without re-encoding where it can.
    implementation(libs.androidx.media3.transformer)
    implementation(libs.androidx.activity.compose)
}
