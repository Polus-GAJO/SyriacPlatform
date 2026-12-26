plugins { alias(libs.plugins.androidApplication) }

android {
    namespace = "org.syriacplatform.sandbox.commerce"
    compileSdk = libs.versions.android.compileSdk.get().toInt()
    defaultConfig {
        applicationId = "org.syriacplatform.sandbox.commerce"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = 1
        versionName = "1.0-registration"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildTypes {
        getByName("release") {
            isDebuggable = false
            isMinifyEnabled = false
            signingConfig = null
        }
    }
    packaging { resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" } }
}
androidComponents {
    beforeVariants(selector().withBuildType("debug")) { it.enable = false }
}
// Register the billing-capable package in Play Console. No product query or
// billing invocation exists in this registration-only Activity.
dependencies { implementation(libs.play.billing) }
