import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_11
    }
}
dependencies {
    implementation(projects.shared)

    implementation(libs.androidx.activity.compose)
    implementation("androidx.lifecycle:lifecycle-viewmodel:2.11.0-beta01")
    implementation(libs.compose.foundation)
    implementation(libs.media3.exoplayer)

    implementation(libs.compose.uiToolingPreview)
    debugImplementation(libs.compose.uiTooling)

    androidTestImplementation(libs.junit)
    androidTestImplementation(libs.androidx.testExt.junit)
    androidTestImplementation(libs.androidx.test.runner)
}

android {
    namespace = "org.syriacplatform"
    compileSdk = libs.versions.android.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "org.syriacplatform"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = 1
        versionName = "1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
    buildTypes {
        getByName("release") {
            isMinifyEnabled = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

// Opt-in two-package device smoke test. Ordinary and release builds retain their existing content path.
val libraryPreviewSetting = providers.gradleProperty("libraryPreviewOccasionIds").orNull
if (libraryPreviewSetting != null) {
    require(gradle.startParameter.taskNames.map { it.trimStart(':') } ==
        listOf("androidApp:assembleDebug")) {
        "Library preview is only supported with :androidApp:assembleDebug."
    }
    require(!providers.gradleProperty("occasionId").isPresent) {
        "Choose the library preview or the single-Occasion preview, not both."
    }
    val ids = libraryPreviewSetting.split(",").map { id ->
        id.trim().toLongOrNull() ?: throw GradleException("Invalid preview Occasion ID: $id")
    }
    require(ids.size >= 2 && ids.all { it > 0L } && ids.distinct().size == ids.size) {
        "Select at least two distinct positive Occasion IDs."
    }

    // Existing generated package roots are inputs only to this build.
    val generatedRoot = rootProject.projectDir.parentFile.resolve("buildtools/build/generated")
    val packages = ids.map { id -> id to generatedRoot.resolve("occasion-$id-preview") }
    packages.forEach { (_, directory) ->
        require(directory.resolve("manifest.json").isFile &&
            directory.resolve("content/occasions.json").isFile) {
            "Prepared preview package missing or incomplete: $directory"
        }
    }

    val output = layout.buildDirectory.dir("generated/occasionLibraryPreviewAssets")
    val catalogFile = output.map { it.file("occasion-library/catalog.txt") }
    val stage = tasks.register<Sync>("prepareOccasionLibraryPreviewAssets") {
        group = "syriacplatform"
        description = "Stages independent existing packages into debug-only library asset roots."
        inputs.property("libraryPreviewOccasionIds", ids)
        packages.forEach { (id, directory) ->
            from(directory) { into("occasion-library/occasion-$id") }
        }
        into(output)
        doLast {
            val catalog = catalogFile.get().asFile
            catalog.parentFile.mkdirs()
            catalog.writeText(ids.joinToString("\n", postfix = "\n"), Charsets.UTF_8)
        }
    }
    android.sourceSets.getByName("debug").assets.srcDir(output)
    tasks.matching { it.name == "mergeDebugAssets" }.configureEach {
        dependsOn(stage)
    }
}
