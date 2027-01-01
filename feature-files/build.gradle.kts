plugins {
    alias(libs.plugins.mff.android.feature)
}

// ZIP tools and the offline file viewer (PDF, Word, PowerPoint, Excel, text and images) opened from "Open with".
android {
    namespace = "com.mrfilefixit.feature.files"
}

dependencies {
    implementation(libs.androidx.core.ktx)
}
