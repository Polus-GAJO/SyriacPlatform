plugins { alias(libs.plugins.androidApplication) }

// Standalone diagnostic. Only the existing pinned Play Integrity SDK; no
// author assets, billing, shared runtime, signing settings or commerce.
android {
    enableKotlin = false
    namespace = "org.syriacplatform.integritydiagnostic"
    compileSdk = libs.versions.android.compileSdk.get().toInt()
    defaultConfig {
        applicationId = "org.syriacplatform"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = 2
        versionName = "1.0-internal-integrity"
    }
    buildTypes.getByName("release") {
        isDebuggable = false
        isMinifyEnabled = false
        signingConfig = null
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}
androidComponents {
    beforeVariants(selector().withBuildType("debug")) { it.enable = false }
}

dependencies { implementation(libs.play.integrity) }
