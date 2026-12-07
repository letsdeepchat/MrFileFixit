plugins {
    alias(libs.plugins.mff.android.library)
    alias(libs.plugins.mff.android.hilt)
}

android {
    namespace = "com.mrfilefixit.core.processing"
}

// Processing engines. Network isolation is enforced by the convention plugin (verifyNetworkIsolation).
dependencies {
    implementation(projects.coreDomain)
    implementation(projects.coreOffice)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.exifinterface)
    implementation(libs.androidx.heifwriter)
    implementation(libs.pdfbox.android)
    // Lift pdfbox-android's transitive Bouncy Castle 1.72 past its known CVEs (used only for PDF encryption).
    constraints {
        implementation(libs.bouncycastle.bcprov) { because("CVE-2024-29857, CVE-2024-30171, CVE-2024-30172") }
        implementation(libs.bouncycastle.bcpkix) { because("keep the Bouncy Castle modules on one version") }
        implementation(libs.bouncycastle.bcutil) { because("keep the Bouncy Castle modules on one version") }
    }
    implementation(libs.mlkit.text.recognition)
    implementation(libs.mlkit.text.recognition.devanagari)
    implementation(libs.mlkit.text.recognition.chinese)
    implementation(libs.mlkit.text.recognition.japanese)
    implementation(libs.mlkit.text.recognition.korean)
    implementation(libs.mlkit.segmentation.selfie)

    // Instrumented tests for the engines that need real Android graphics (PDF compression).
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.kotlinx.coroutines.test)
}
