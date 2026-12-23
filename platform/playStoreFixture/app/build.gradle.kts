plugins { alias(libs.plugins.androidApplication) }

android {
    namespace = "org.syriacplatform.commerce.fixture"
    compileSdk = libs.versions.android.compileSdk.get().toInt()
    defaultConfig {
        applicationId = "org.syriacplatform.commerce.fixture"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = 4
        versionName = "1.3-internal"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildTypes {
        getByName("release") {
            isDebuggable = false
            isMinifyEnabled = false
            // Intentionally unsigned; use a dedicated upload key outside Gradle.
            signingConfig = null
        }
    }
    packaging { resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" } }
}
androidComponents {
    beforeVariants(selector().withBuildType("debug")) { it.enable = false }
}
// Pinned Play service SDK only; no shared or regular app dependency.
dependencies { implementation(libs.play.billing) }

