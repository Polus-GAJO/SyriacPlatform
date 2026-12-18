import javax.inject.Inject
import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileSystemOperations
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault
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
    // Optional existing Occasions development debug key, matching the Shhimo
    // per-app approach. Keep keys outside Git; leave normal debug signing
    // unchanged when no property is provided.
    providers.gradleProperty("occasionsDebugKeystore").orNull?.let { path ->
        require(path.isNotBlank()) { "occasionsDebugKeystore must not be blank" }
        val debugKey = file(path)
        require(debugKey.isFile) { "Occasions debug keystore does not exist: $debugKey" }
        signingConfigs.getByName("debug").apply {
            storeFile = debugKey
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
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

// A typed output property lets AGP wire generated assets and their producing task together.
@DisableCachingByDefault(because = "Local preview stages existing author packages")
abstract class PrepareOccasionLibraryPreviewAssets : DefaultTask() {
    @get:Input
    abstract val occasionIds: ListProperty<Long>

    @get:Input
    abstract val durablePreview: Property<Boolean>

    @get:Input
    abstract val managementPreview: Property<Boolean>

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.ABSOLUTE)
    abstract val packageDirectories: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @get:Inject
    abstract val fileSystemOperations: FileSystemOperations

    @TaskAction
    fun stagePackages() {
        val ids = occasionIds.get()
        val packageRoots = packageDirectories.files.associateBy { it.name }
        val destination = outputDirectory.get().asFile
        // Sync replaces only this task-owned generated output; inputs remain untouched.
        fileSystemOperations.sync {
            into(destination)
            ids.forEach { id ->
                from(packageRoots.getValue("occasion-$id-preview")) {
                    into("occasion-library/occasion-$id")
                }
            }
        }
        val catalog = destination.resolve("occasion-library/catalog.txt")
        catalog.parentFile.mkdirs()
        catalog.writeText(ids.joinToString("\n", postfix = "\n"), Charsets.UTF_8)
        if (durablePreview.get()) {
            ids.forEach { id ->
                val root = destination.resolve("occasion-library/occasion-$id")
                val entries = root.walkTopDown().filter { it.isFile }.map { file ->
                    val relative = file.relativeTo(root).invariantSeparatorsPath
                    require(relative.none { it.code in 0..31 || it.code in 127..159 }) {
                        "Unsupported path in durable preview: $relative"
                    }
                    "$relative\t${file.length()}"
                }.sorted().toList()
                catalog.parentFile.resolve("inventory-$id.txt")
                    .writeText(entries.joinToString("\n", postfix = "\n"), Charsets.UTF_8)
            }
            catalog.parentFile.resolve("durable.txt").writeText("1\n", Charsets.UTF_8)
            if (managementPreview.get()) {
                catalog.parentFile.resolve("management.txt").writeText("1\n", Charsets.UTF_8)
            }
        }
    }
}

// Opt-in two-package device smoke test. Ordinary and release builds retain their existing content path.
val libraryPreviewSetting = providers.gradleProperty("libraryPreviewOccasionIds").orNull
val durableSetting = providers.gradleProperty("libraryDurablePreview").orNull
require(durableSetting == null || (durableSetting == "true" && libraryPreviewSetting != null)) {
    "Use -PlibraryDurablePreview=true only with the explicit debug library preview."
}
val managementSetting = providers.gradleProperty("libraryManagementPreview").orNull
require(managementSetting == null || (managementSetting == "true" && durableSetting == "true")) {
    "Use -PlibraryManagementPreview=true only with the durable debug library preview."
}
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
    val stage = tasks.register<PrepareOccasionLibraryPreviewAssets>("prepareOccasionLibraryPreviewAssets") {
        group = "syriacplatform"
        description = "Stages independent existing packages into debug-only library asset roots."
        occasionIds.set(ids)
        durablePreview.set(durableSetting == "true")
        managementPreview.set(managementSetting == "true")
        packageDirectories.from(packages.map { it.second })
        outputDirectory.set(output)
    }
    androidComponents {
        onVariants(selector().withBuildType("debug")) { variant ->
            requireNotNull(variant.sources.assets).addGeneratedSourceDirectory(
                stage, PrepareOccasionLibraryPreviewAssets::outputDirectory
            )
        }
    }
}
