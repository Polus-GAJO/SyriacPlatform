import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

kotlin {
    compilerOptions { jvmTarget = JvmTarget.JVM_11 }
}

dependencies {
    implementation(projects.shared)
    implementation(libs.androidx.activity.compose)
    implementation("androidx.lifecycle:lifecycle-viewmodel:2.11.0-beta01")
    implementation(libs.compose.foundation)
    implementation(libs.media3.exoplayer)
    implementation(libs.compose.uiToolingPreview)
    debugImplementation(libs.compose.uiTooling)
}

android {
    namespace = "org.syriacplatform"
    compileSdk = libs.versions.android.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "org.syriacplatform.shhimo"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = 3
        versionName = "0.1.0-beta.2"
    }

    // Optional existing beta debug key; never copy the key into the repository.
    // Without this property, retain the normal local Android debug signing config.
    providers.gradleProperty("shhimoBetaKeystore").orNull?.let { path ->
        require(path.isNotBlank()) { "shhimoBetaKeystore must not be blank" }
        val betaKey = file(path)
        require(betaKey.isFile) { "Shhimo beta keystore does not exist: $betaKey" }
        signingConfigs.getByName("debug").apply {
            storeFile = betaKey
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    // Debug assets are loaded from shhimoApp/src/debug/assets by Android Gradle Plugin.
    // Keep the local Shhimo media package independent of androidApp.

    buildTypes {
        getByName("release") { isMinifyEnabled = false }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}
