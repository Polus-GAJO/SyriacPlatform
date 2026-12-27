import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

kotlin { compilerOptions { jvmTarget = JvmTarget.JVM_11 } }

val input = file(providers.gradleProperty("occasionCommerceNetworkAssets").get())
val fixtureDir = input.resolve("commerce-network")
val exactFiles = setOf("config.json", "catalog.json", "catalog-signature.hex", "free-archive.base64", "previous-config.json")
require(input.isDirectory && input.isAbsolute && input.canonicalFile == input.absoluteFile &&
    !input.canonicalFile.toPath().startsWith(rootProject.projectDir.parentFile.canonicalFile.toPath()) &&
    input.list()?.toSet() == setOf("commerce-network") &&
    fixtureDir.isDirectory && fixtureDir.canonicalFile == fixtureDir.absoluteFile &&
    fixtureDir.list()?.toSet() == exactFiles &&
    exactFiles.all { name ->
        val asset = fixtureDir.resolve(name)
        asset.isFile && asset.canonicalFile == asset.absoluteFile && asset.length() in 1L..90000L
    }) { "Only the generated public network fixture asset directory outside the repository is permitted." }

val internalRelease = providers.gradleProperty("occasionCommerceNetworkInternalRelease").orNull == "true"

val restoreRelease = providers.gradleProperty("occasionCommerceRestoreSdk").orNull == "true"
require(!restoreRelease || internalRelease)

android {
    namespace = "org.syriacplatform.sandbox.commerce"
    compileSdk = libs.versions.android.compileSdk.get().toInt()
    defaultConfig {
        applicationId = "org.syriacplatform.sandbox.commerce"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = if (restoreRelease) 4 else if (internalRelease) 3 else 1
        versionName = if (restoreRelease) "1.3-restore-internal" else if (internalRelease) "1.2-network-internal" else "1.0-network-test"
    }
    buildTypes.getByName("release") {
        isDebuggable = false
        isMinifyEnabled = false
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    sourceSets.getByName("main").assets.srcDir(input)
    packaging { resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" } }
}

dependencies {
    implementation(project(":shared"))
    implementation(libs.androidx.activity.compose)
    implementation(libs.compose.runtime)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
}
