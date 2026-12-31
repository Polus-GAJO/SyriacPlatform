import javax.inject.Inject
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.MessageDigest
import java.util.zip.ZipFile
import groovy.json.JsonSlurper
import groovy.json.JsonOutput
import java.security.spec.ECGenParameterSpec
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.InputFile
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


// The remote-device sandbox is a separately installable debug APK. No effect
// on ordinary preview / release builds; never stage a real ZIP into this APK.
val remoteSandboxSetting = providers.gradleProperty("remoteSandboxDevicePreview").orNull
val remoteSandboxRunId = providers.gradleProperty("remoteSandboxCandidateRunId").orNull
val remoteSandboxEnabled = remoteSandboxSetting != null
val readerIntegrationEnabled = providers.gradleProperty("occasionCommerceReaderIntegration").orNull == "true"
val internalBundleOnly = providers.gradleProperty("occasionProductionInternalBundle").orNull == "true"
val firstFreeLibraryCompile = providers.gradleProperty("occasionProductionFreeLibraryCompileCheck").orNull == "true" ||
    providers.gradleProperty("occasionProductionFreeLibraryInternalBundle").orNull == "true"
val firstFreeLibraryUiBundle = providers.gradleProperty("occasionProductionFreeLibraryUiInternalBundle").orNull == "true"
val billingInternalBundle = providers.gradleProperty("occasionProductionBillingInternalBundle").orNull == "true"
val paidLibraryBundle = providers.gradleProperty("occasionProductionPaidLibraryInternalBundle").orNull == "true"
val paidLibraryCompile = providers.gradleProperty("occasionProductionPaidLibraryCompileCheck").orNull == "true"
val internalVerification = providers.gradleProperty("occasionProductionCompileCheck").orNull == "true" || internalBundleOnly
require(!remoteSandboxEnabled || (remoteSandboxSetting == "true" &&
    remoteSandboxRunId?.matches(Regex("[0-9a-f]{32}")) == true &&
    gradle.startParameter.taskNames.map { it.trimStart(':') } == listOf("androidApp:assembleDebug") &&
    !providers.gradleProperty("occasionId").isPresent &&
    !providers.gradleProperty("libraryPreviewOccasionIds").isPresent &&
    !providers.gradleProperty("libraryDurablePreview").isPresent &&
    !providers.gradleProperty("libraryManagementPreview").isPresent)) {
    "Remote sandbox requires only explicit :androidApp:assembleDebug and the candidate run ID."
}
require(remoteSandboxEnabled || remoteSandboxRunId == null) {
    "Remote sandbox candidate run ID requires remoteSandboxDevicePreview=true."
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
    // The separate reader test must never use the ordinary Occasions key,
    // even if occasionsDebugKeystore is inherited from user Gradle settings.
    if (!readerIntegrationEnabled && !internalVerification) {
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
    } else if (readerIntegrationEnabled) {
        logger.lifecycle("READER INTEGRATION USES DEFAULT DEBUG SIGNING / NORMAL APP KEY IGNORED")
    } else {
        logger.lifecycle("INTERNAL VERIFICATION / NORMAL DEBUG KEY IGNORED")
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
    buildTypes {
        if (remoteSandboxEnabled) {
            getByName("debug") { applicationIdSuffix = ".r2sandbox" }
        }
        if (readerIntegrationEnabled) {
            getByName("debug") { applicationIdSuffix = ".commerceintegration" }
        }
        getByName("release") {
            isMinifyEnabled = false
            if (internalBundleOnly) signingConfig = null
        }
    }
    // The same real release launcher in both explicitly guarded modes.
    sourceSets.getByName("release").kotlin.directories.add(
        if (paidLibraryCompile || paidLibraryBundle) "src/productionPaidLibraryCompile/kotlin"
        else if (firstFreeLibraryCompile) "src/productionFreeLibraryCompile/kotlin"
        else if (internalVerification) "src/productionInternalCompile/kotlin" else "src/heldRelease/kotlin"
    )
    if (firstFreeLibraryUiBundle) {
        // Only these guarded V5/V6 releases get the image copied from the author's
        // accepted local asset. It must pass the settings pin and bundle audit.
        sourceSets.getByName("release").assets.directories.add(
            file("build/held-v5-ui-assets").absolutePath
        )
    }
    if (paidLibraryBundle) {
        sourceSets.getByName("release").assets.directories.add(
            file("build/held-v7-public-config").absolutePath
        )
    }
    if (internalVerification) {
        sourceSets.getByName("release").manifest.srcFile(
            if (billingInternalBundle) "src/productionBillingInternal/AndroidManifest.xml"
            else "src/productionInternalCompile/AndroidManifest.xml"
        )
    }
    if (remoteSandboxEnabled) {
        sourceSets.getByName("debug").manifest.srcFile("src/r2Sandbox/AndroidManifest.xml")
    }
    if (readerIntegrationEnabled) {
        sourceSets.getByName("debug").manifest.srcFile("src/commerceReaderIntegration/AndroidManifest.xml")
        sourceSets.getByName("debug").assets.directories.add(rootProject.file("commerceOfflineSandbox/src/main/assets").absolutePath)
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

// Play internal versions 1 and 2 already belong to the same app ID.
// Reserve the next real-app candidate identity without changing debug builds.
// The only packaging exception below is the exact unsigned internal AAB.
androidComponents {
    onVariants(selector().withBuildType("release")) { variant ->
        variant.outputs.forEach { output ->
            if (paidLibraryBundle) {
                output.versionCode.set(7)
                output.versionName.set("1.0-internal-library-paid-test")
            } else if (billingInternalBundle) {
                output.versionCode.set(6)
                output.versionName.set("1.0-internal-library-billing")
            } else if (firstFreeLibraryUiBundle) {
                output.versionCode.set(5)
                output.versionName.set("1.0-internal-library-ui")
            } else if (firstFreeLibraryCompile) {
                output.versionCode.set(4)
                output.versionName.set("1.0-internal-library")
            } else {
                output.versionCode.set(3)
                output.versionName.set("1.0-internal")
            }
        }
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


// Test-only catalog signer. The private key exists only in this task's memory;
// only the corrected, locally derived metadata, public pin and signature
// are staged as assets. Never modify the retained candidate or archive.
@DisableCachingByDefault(because = "A new ephemeral sandbox catalog key is generated for each explicit build")
abstract class PrepareRemoteOccasionSandboxAssets : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val catalogFile: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val anchorFile: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val archiveFile: RegularFileProperty

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @TaskAction
    fun stageCatalog() {
        val retained = catalogFile.get().asFile.readBytes()
        val anchor = anchorFile.get().asFile.readBytes()
        require(retained.size in 1..2 * 1024 * 1024 && anchor.size in 1..4096)
        val anchorData = JsonSlurper().parseText(anchor.decodeToString(throwOnInvalidSequence = true)) as Map<*, *>
        val catalogData = (JsonSlurper().parseText(retained.decodeToString(throwOnInvalidSequence = true)) as Map<*, *>).toMutableMap()
        require(catalogData["channel"] == "SANDBOX" &&
            (catalogData["catalogSequence"] as Number).toLong() == 1L)
        val entry = ((catalogData["entries"] as List<*>).single() as Map<*, *>).toMutableMap()
        val revision = entry["revision"] as Map<*, *>
        val artifact = entry["artifact"] as Map<*, *>
        val id = (anchorData["occasionId"] as Number).toLong()
        require(id == 370L && (revision["occasionId"] as Number).toLong() == id &&
            revision["packageId"] == anchorData["packageId"] &&
            revision["contentVersion"] == anchorData["contentVersion"] &&
            artifact["archiveSha256"] == anchorData["archiveSha256"] &&
            (artifact["downloadSizeBytes"] as Number).toLong() == (anchorData["downloadSizeBytes"] as Number).toLong() &&
            (artifact["installedSizeBytes"] as Number).toLong() == (anchorData["installedSizeBytes"] as Number).toLong())
        val archive = archiveFile.get().asFile
        val expectedHash = anchorData["archiveSha256"] as String
        require(expectedHash.matches(Regex("sha256:[0-9a-f]{64}")) &&
            archive.name == "occasion-$id-${expectedHash.removePrefix("sha256:")}.zip" &&
            archive.name == anchorData["objectKey"] && archive.length() == (anchorData["downloadSizeBytes"] as Number).toLong())
        val digest = MessageDigest.getInstance("SHA-256")
        archive.inputStream().use { input ->
            val buffer = ByteArray(65536)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        val actualHash = "sha256:" + digest.digest().joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0') }
        require(actualHash == expectedHash) { "Approved archive SHA-256 mismatch." }

        // Exact already-approved bytes, not editable exports or packageName.
        val title = ZipFile(archive, Charsets.UTF_8).use { zip ->
            val matches = zip.entries().asSequence().filter { it.name == "content/occasions.json" }.toList()
            val item = matches.single()
            require(!item.isDirectory && item.size in 1L..(2L * 1024 * 1024))
            val bytes = zip.getInputStream(item).use { it.readNBytes(2 * 1024 * 1024 + 1) }
            require(bytes.size.toLong() == item.size)
            val collection = JsonSlurper().parseText(bytes.decodeToString(throwOnInvalidSequence = true)) as Map<*, *>
            val occasion = (collection["items"] as List<*>).single() as Map<*, *>
            require((occasion["id"] as Number).toLong() == id)
            (occasion["name"] as String).also { require(it.isNotBlank()) }
        }
        entry["title"] = title
        catalogData["entries"] = listOf(entry)
        // Signed metadata changed; advance only the isolated catalog sequence.
        // The package/content version, release number, and exact ZIP stay unchanged.
        catalogData["catalogSequence"] = 2L
        val payload = JsonOutput.toJson(catalogData).toByteArray(Charsets.UTF_8)
        require(payload.size in 1..2 * 1024 * 1024)
        logger.lifecycle("R2 SANDBOX SIGNED CATALOG AUTHORED TITLE VERIFIED: OccN=$id; catalogSequence=2")
        val key = KeyPairGenerator.getInstance("EC").apply {
            initialize(ECGenParameterSpec("secp256r1"))
        }.generateKeyPair()
        // Exact v1 framing from shared remoteCatalogSigningInput; test-only.
        val frame = "SyriacPlatform/Occasions/RemoteCatalog/v1\nSANDBOX\nr2-device-sandbox-v1\n"
            .toByteArray(Charsets.UTF_8)
        val signature = Signature.getInstance("SHA256withECDSA").run {
            initSign(key.private)
            update(frame)
            update(payload)
            sign()
        }
        val base = outputDirectory.get().asFile
        val destination = base.resolve("remote-occasion-sandbox")
        destination.mkdirs()
        destination.resolve("catalog.json").writeBytes(payload)
        destination.resolve("anchor.json").writeBytes(anchor)
        destination.resolve("signature.der").writeBytes(signature)
        destination.resolve("public.der").writeBytes(key.public.encoded)
        require(base.walkTopDown().filter { it.isFile }.map {
            it.relativeTo(base).invariantSeparatorsPath
        }.toSet() == setOf("remote-occasion-sandbox/catalog.json", "remote-occasion-sandbox/anchor.json",
            "remote-occasion-sandbox/signature.der", "remote-occasion-sandbox/public.der")) {
            "Unexpected generated sandbox asset."
        }
    }
}

if (remoteSandboxEnabled) {
    val workspace = rootProject.projectDir.parentFile
    val catalog = workspace.resolve("buildtools/build/sandbox-candidates/$remoteSandboxRunId/validated/candidate-catalog.json")
    val anchor = workspace.resolve("tools/R2SandboxOccasion370.json")
    require(catalog.isFile && anchor.isFile) { "Approved candidate metadata missing." }
    val anchorData = JsonSlurper().parseText(anchor.readText(Charsets.UTF_8)) as Map<*, *>
    val objectKey = anchorData["objectKey"] as String
    require(objectKey.matches(Regex("occasion-370-[0-9a-f]{64}\\.zip"))) { "Unexpected candidate object key." }
    val archive = catalog.parentFile.resolve(objectKey)
    require(archive.isFile) { "Approved candidate ZIP missing." }
    val stage = tasks.register<PrepareRemoteOccasionSandboxAssets>("prepareRemoteOccasionSandboxAssets") {
        group = "syriacplatform"
        catalogFile.set(catalog)
        anchorFile.set(anchor)
        archiveFile.set(archive)
        outputDirectory.set(layout.buildDirectory.dir("generated/remoteOccasionSandboxAssets"))
        outputs.upToDateWhen { false }
    }
    androidComponents {
        onVariants(selector().withBuildType("debug")) { variant ->
            requireNotNull(variant.sources.assets).addGeneratedSourceDirectory(
                stage, PrepareRemoteOccasionSandboxAssets::outputDirectory
            )
        }
    }
}


// General release packaging remains held, including aggregate tasks.
// The exact internal bundle mode may run AGP's required bundle tasks only:
// signReleaseBundle is AGP's unsigned-output task too, not permission to sign.
// APK assembly/install are never enabled by this exception.
val refuseOccasionsReleasePackaging = tasks.register("refuseOccasionsReleasePackaging") {
    group = "verification"
    description = "Fails closed until the production Occasions release is approved and wired."
    doLast {
        throw GradleException("Occasions production APK/AAB is not enabled. Use the isolated compile check.")
    }
}
val heldOccasionsReleaseTasks = setOf(
    "packageRelease", "packageReleaseBundle", "signReleaseBundle",
    "buildReleasePreBundle", "packageReleaseUniversalApk",
    "assembleRelease", "bundleRelease", "installRelease"
)
val internalUnsignedBundleTasks = setOf("bundleRelease", "packageReleaseBundle", "signReleaseBundle", "buildReleasePreBundle")
tasks.configureEach {
    if (name in heldOccasionsReleaseTasks && !(internalBundleOnly && name in internalUnsignedBundleTasks)) {
        dependsOn(refuseOccasionsReleasePackaging)
    }
}
