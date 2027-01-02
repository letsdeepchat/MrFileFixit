
plugins {
    alias(libs.plugins.mff.android.application)
    alias(libs.plugins.mff.android.hilt)
    alias(libs.plugins.kotlin.serialization)
}

/** Secrets come from Gradle properties or environment variables, never from source control. */
fun secret(name: String): String? =
    providers.gradleProperty(name).orNull ?: providers.environmentVariable(name).orNull

android {
    namespace = "com.mrfilefixit.app"

    defaultConfig {
        applicationId = "com.mrfilefixit.app"
        versionCode = 27
        versionName = "1.4.2"
        // The optional UPI / PayPal support screen, in every build including Play. There is no Play Billing, so the
        // listing carries no "In-app purchases" label. -Pmff.donations=false leaves the screen out.
        val donations = providers.gradleProperty("mff.donations").orNull?.toBooleanStrict() ?: true
        buildConfigField("boolean", "DONATIONS_ENABLED", donations.toString())
        // Phone builds pass -Pmff.abis=arm64-v8a,armeabi-v7a so the APK carries native code only for phone chips;
        // x86 and x86_64 are for emulators. Without the property every chip type is kept, for local emulators.
        providers.gradleProperty("mff.abis").orNull?.let { abis -> ndk { abiFilters += abis.split(",") } }
    }

    androidResources {
        // Only ship the locales we translate, which also shrinks the APK.
        localeFilters += listOf("en", "hi", "ta", "te", "ml", "kn", "zh-rCN", "es", "ar", "ko")
    }

    signingConfigs {
        create("release") {
            val path = secret("MFF_KEYSTORE_PATH")
            if (path != null) {
                storeFile = file(path)
                storePassword = secret("MFF_KEYSTORE_PASSWORD")
                keyAlias = secret("MFF_KEY_ALIAS")
                keyPassword = secret("MFF_KEY_PASSWORD")
            }
        }
    }

    // The in-app language picker switches language without Play's on-demand language download, so every
    // language ships in the base APK instead of per-language splits.
    bundle {
        language {
            enableSplit = false
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // The app has no C/C++ of its own; this ships whatever symbol tables the bundled ML Kit libraries keep, so
            // Play Console can symbolicate native crashes where it is able to.
            ndk { debugSymbolLevel = "SYMBOL_TABLE" }
            // CI passes -Pmff.ciRelease=true to build and launch the minified app without the upload key; that APK is
            // debug-signed and never uploaded. Without the property and without the key, the build stays unsigned.
            signingConfig = signingConfigs.getByName("release").takeIf { it.storeFile != null }
                ?: signingConfigs.getByName("debug").takeIf {
                    providers.gradleProperty("mff.ciRelease").orNull?.toBooleanStrict() == true
                }
        }
    }

    buildFeatures {
        buildConfig = true
    }
}

dependencies {
    implementation(projects.coreDomain)
    implementation(projects.coreUi)
    implementation(projects.coreProcessing)
    implementation(projects.coreStorage)
    implementation(projects.featureExam)
    implementation(projects.featurePdf)
    implementation(projects.featureImage)
    implementation(projects.featureScan)
    implementation(projects.featureOcr)
    implementation(projects.featureResume)
    implementation(projects.featureFiles)
    implementation(projects.featurePlayer)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.hilt.navigation.compose)
    implementation(libs.hilt.work)
    ksp(libs.hilt.androidx.compiler)
    implementation(libs.androidx.work.runtime)
    implementation(libs.androidx.profileinstaller)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.timber)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.bundles.compose)
    implementation(libs.bundles.compose.adaptive)
    implementation(libs.androidx.compose.material3.navigation.suite)
    debugImplementation(libs.androidx.compose.ui.tooling)

    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
