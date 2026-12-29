plugins { alias(libs.plugins.androidApplication) }

// Deliberately no dependencies, generated assets, content, signing settings,
// network SDK, shared module, or production-commerce composition.
android {
    enableKotlin = false
    namespace = "org.syriacplatform.internaldiagnostic"
    compileSdk = libs.versions.android.compileSdk.get().toInt()
    defaultConfig {
        applicationId = "org.syriacplatform"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = 1
        versionName = "1.0-internal-identity"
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
