import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlinSerialization)
}

kotlin {
    
    androidLibrary {
       namespace = "org.syriacplatform.shared"
       compileSdk = libs.versions.android.compileSdk.get().toInt()
       minSdk = libs.versions.android.minSdk.get().toInt()
    
       compilerOptions {
           jvmTarget = JvmTarget.JVM_11
       }
       androidResources {
           enable = true
       }
       withHostTest {
           isIncludeAndroidResources = true
       }
    }
    
    sourceSets {
        if (providers.gradleProperty("occasionCommerceOfflineSandbox").orNull == "true") {
            getByName("androidMain").kotlin.srcDir("src/occasionCommerceOfflineSandbox/kotlin")
        }
        if (providers.gradleProperty("entitlementDeviceSandbox").orNull == "true") {
            getByName("androidMain").kotlin.srcDir("src/entitlementDeviceSandbox/kotlin")
        }
        val playHost = providers.gradleProperty("playBillingReadOnlyHostTest").orNull == "true"
        val playDevice = providers.gradleProperty("playBillingReadOnlyDevice").orNull == "true"
        val checkoutHost = providers.gradleProperty("occasionCommerceCheckoutHostTest").orNull == "true"
        val networkFixture = providers.gradleProperty("occasionCommerceNetworkSandbox").orNull == "true"
        val restoreSdkFlag = providers.gradleProperty("occasionCommerceRestoreSdk").orNull
        require(restoreSdkFlag == null || (restoreSdkFlag == "true" && networkFixture &&
            providers.gradleProperty("occasionCommerceNetworkInternalRelease").orNull == "true")) {
            "Restore SDK requires the isolated network fixture."
        }
        val restoreSdk = checkoutHost || (networkFixture && restoreSdkFlag == "true")
        // Settings restrict this to the exact guarded compile or unsigned AAB task.
        val productionSdk = providers.gradleProperty("occasionProductionCompileCheck").orNull == "true" ||
            providers.gradleProperty("occasionProductionInternalBundle").orNull == "true" ||
            providers.gradleProperty("occasionProductionPaidLibraryHostTest").orNull == "true"
        if (restoreSdk || productionSdk) {
            getByName("androidMain").kotlin.srcDir("src/occasionIntegritySdk/kotlin")
        }
        if (productionSdk) {
            getByName("androidMain").kotlin.srcDir("src/occasionProductionIntegrity/kotlin")
        }
        if (providers.gradleProperty("occasionProductionFreeLibraryCompileCheck").orNull == "true" ||
            providers.gradleProperty("occasionProductionFreeLibraryInternalBundle").orNull == "true") {
            check(productionSdk)
            getByName("androidMain").kotlin.srcDir("src/occasionProductionFreeLibrary/kotlin")
        }
        if (restoreSdk) {
            getByName("androidMain").kotlin.srcDir("src/occasionRestoreIntegrity/kotlin")
        }
        if (playHost || playDevice || checkoutHost || networkFixture || productionSdk) {
            getByName("androidMain").kotlin.srcDir("src/playBillingSdkProjection/kotlin")
        }
        if (playHost || playDevice || checkoutHost || networkFixture) {
            getByName("androidMain").kotlin.srcDir("src/playBillingReadOnly/kotlin")
        }
        if (playHost || checkoutHost) {
            getByName("androidHostTest").kotlin.srcDir("src/playBillingReadOnlyHostTest/kotlin")
        }
        if (checkoutHost) {
            getByName("androidHostTest").kotlin.srcDir("src/occasionCommerceCheckoutHostTest/kotlin")
        }
        if (checkoutHost || networkFixture) {
            getByName("androidMain").kotlin.srcDir("src/occasionCommerceCheckout/kotlin")
            if (!restoreSdk) getByName("androidMain").kotlin.srcDir("src/occasionCommerceCheckoutNoRestore/kotlin")
        }
        if (playDevice) {
            getByName("androidMain").kotlin.srcDir("src/playBillingReadOnlyDevice/kotlin")
        }
        androidMain.dependencies {
            if (playHost || playDevice || checkoutHost || networkFixture || productionSdk) {
                implementation(libs.play.billing)
            }
            // Ordinary debug apps do not include the SDK. Production SDK is
            // explicit internal verification; the sandbox retains its own SDK path.
            if (restoreSdk || productionSdk) {
                implementation(libs.play.integrity)
            }
            implementation(libs.compose.uiToolingPreview)
        }
        commonMain.dependencies {
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.material3)
            implementation(libs.compose.ui)
            implementation(libs.compose.components.resources)
            implementation(libs.compose.uiToolingPreview)
            implementation(libs.androidx.lifecycle.viewmodelCompose)
            implementation(libs.androidx.lifecycle.runtimeCompose)
            implementation(libs.kotlinx.serialization.json)

        }
        commonTest.dependencies {
           implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}

dependencies {
    androidRuntimeClasspath(libs.compose.uiTooling)
}

val buildtoolsProject =
    project(":buildtools")

val developmentContentConfigFile =
    rootProject.projectDir
        .parentFile
        .resolve(
            "development-content.properties"
        )

val developmentContentProperties =
    Properties().apply {
        if (developmentContentConfigFile.isFile) {
            developmentContentConfigFile
                .inputStream()
                .use(::load)
        }
    }

val commandLineOccasionId =
    providers.gradleProperty(
        "occasionId"
    )
        .orNull

val configuredOccasionId =
    commandLineOccasionId
        ?: developmentContentProperties
            .getProperty("occasionId")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }

val androidAppRequested =
    gradle.startParameter.taskNames
        .any { requestedTask ->
            val normalizedTask =
                if (requestedTask.startsWith(":")) {
                    requestedTask
                } else {
                    ":$requestedTask"
                }

            normalizedTask == ":androidApp" ||
                    normalizedTask.startsWith(
                        ":androidApp:"
                    )
        }

val libraryPreviewEnabled = providers.gradleProperty("libraryPreviewOccasionIds").isPresent
val remoteSandboxDeviceEnabled = providers.gradleProperty("remoteSandboxDevicePreview").orNull == "true"

// Compile the actual reader alongside the remote host contract tests without
// generating author content or producing/installing an APK. The explicit
// exact-task guard prevents this from becoming a normal build bypass.
val readerCompileCheck = providers.gradleProperty("occasionReaderCompileCheck").orNull
require(readerCompileCheck == null || (readerCompileCheck == "true" &&
    gradle.startParameter.taskNames.map { it.trimStart(':') } ==
        listOf("shared:testAndroidHostTest", "androidApp:compileDebugKotlin") &&
    providers.gradleProperty("remoteCatalogContractTest").orNull == "true" &&
    commandLineOccasionId == null && !libraryPreviewEnabled && !remoteSandboxDeviceEnabled)) {
    "Reader compile check requires only the remote catalog host tests and :androidApp:compileDebugKotlin."
}

// The exact-task and conflict guard lives in settings; this mode stages no author resources.
val productionCompileCheck = providers.gradleProperty("occasionProductionCompileCheck").orNull == "true" ||
    providers.gradleProperty("occasionProductionInternalBundle").orNull == "true"
val readerIntegrationEnabled = providers.gradleProperty("occasionCommerceReaderIntegration").orNull == "true"
val developmentContentEnabled =
    !productionCompileCheck && readerCompileCheck == null && !readerIntegrationEnabled && !libraryPreviewEnabled && !remoteSandboxDeviceEnabled &&
        (androidAppRequested || commandLineOccasionId != null)

if (
    !productionCompileCheck && readerCompileCheck == null && !readerIntegrationEnabled && androidAppRequested &&
    !libraryPreviewEnabled && !remoteSandboxDeviceEnabled && configuredOccasionId == null
) {
    throw GradleException(
        "Reference App development content is not configured. " +
                "Create development-content.properties in " +
                "${rootProject.projectDir.parentFile} and set " +
                "occasionId to a positive integer."
    )
}

if (developmentContentEnabled) {
    require(
        configuredOccasionId
            ?.toLongOrNull()
            ?.let { it > 0L } == true
    ) {
        "occasionId must be a positive integer."
    }
}

val effectiveOccasionId =
    configuredOccasionId ?: "1"

tasks.withType<Test>().configureEach {
    if (name == "testAndroidHostTest") {
        val auditPackageDir = providers.gradleProperty("auditPackageDir").orNull
        val compareOld = providers.gradleProperty("compareOldPackageDir").orNull
        val compareNew = providers.gradleProperty("compareNewPackageDir").orNull
        require((compareOld == null) == (compareNew == null)) { "Both comparison directories are required." }
        val libraryA = providers.gradleProperty("libraryPackageA").orNull
        val libraryB = providers.gradleProperty("libraryPackageB").orNull
        val libraryOccasionA = providers.gradleProperty("libraryOccasionA").orNull
        val libraryOccasionB = providers.gradleProperty("libraryOccasionB").orNull
        val libraryInputs = listOf(libraryA, libraryB, libraryOccasionA, libraryOccasionB)
        val libraryRequested = libraryInputs.any { it != null }
        require(!libraryRequested || libraryInputs.all { !it.isNullOrBlank() }) {
            "Specify both library package directories and both Occasion IDs."
        }
        require(!libraryRequested || (auditPackageDir == null && compareOld == null)) {
            "Choose library integration, audit, or comparison separately."
        }
        require(auditPackageDir == null || compareOld == null) { "Choose audit or comparison, not both." }
        val remoteCatalogRequested = providers.gradleProperty("remoteCatalogContractTest").orNull == "true"
        val remoteRealPackageRequested = providers.gradleProperty("remoteRealPackageTest").orNull == "true"
        val sandboxCandidateId = providers.gradleProperty("sandboxCandidateId").orNull
        val sandboxCandidateOccasion = providers.gradleProperty("sandboxCandidateOccasion").orNull
        val sandboxCandidateRequested = sandboxCandidateId != null || sandboxCandidateOccasion != null
        val sandboxDownloadedRunId = providers.gradleProperty("sandboxDownloadedRunId").orNull
        val sandboxDownloadedRequested = sandboxDownloadedRunId != null
        require(!sandboxDownloadedRequested || (sandboxDownloadedRunId?.matches(Regex("[0-9a-f]{32}")) == true &&
            !sandboxCandidateRequested && !libraryRequested && !remoteCatalogRequested && !remoteRealPackageRequested &&
            auditPackageDir == null && compareOld == null && !developmentContentEnabled && !libraryPreviewEnabled &&
            !providers.gradleProperty("searchBenchmarkPackage").isPresent)) {
            "Choose only the downloaded sandbox run ID without other test modes or APK inputs."
        }
        require(!sandboxCandidateRequested || (sandboxCandidateId?.matches(Regex("[0-9a-f]{32}")) == true &&
            sandboxCandidateOccasion?.toLongOrNull()?.let { it > 0 && it.toString() == sandboxCandidateOccasion } == true &&
            !libraryRequested && !remoteCatalogRequested && !remoteRealPackageRequested &&
            auditPackageDir == null && compareOld == null && !developmentContentEnabled && !libraryPreviewEnabled &&
            !providers.gradleProperty("searchBenchmarkPackage").isPresent)) {
            "Choose only a fresh sandbox candidate ID and occasion, without library, audit, benchmark or APK inputs."
        }
        require(!remoteRealPackageRequested || (libraryRequested && !remoteCatalogRequested &&
            !developmentContentEnabled && !libraryPreviewEnabled &&
            !providers.gradleProperty("searchBenchmarkPackage").isPresent)) {
            "Choose real remote package round-trip with explicit library package paths and IDs only."
        }
        require(!remoteCatalogRequested || (!libraryRequested && auditPackageDir == null && compareOld == null &&
            !providers.gradleProperty("searchBenchmarkPackage").isPresent && !developmentContentEnabled)) {
            "Choose remote catalog contract tests without package/preview/audit/benchmark inputs."
        }
        val publicationDraftRunId = providers.gradleProperty("publicationDraftRunId").orNull
        if (publicationDraftRunId != null) {
            require(publicationDraftRunId.matches(Regex("[0-9a-f]{32}")))
            val draftRoot = buildtoolsProject.layout.buildDirectory.dir("publication-drafts/$publicationDraftRunId").get().asFile
            systemProperty("syriacplatform.publication.draftRoot", draftRoot.absolutePath)
            filter.includeTestsMatching("org.syriacplatform.content.library.RemoteRealOccasionArchiveTest.preparePublicationDraftArchives")
            testLogging.showStandardStreams = true
            outputs.upToDateWhen { false }
        } else if (sandboxDownloadedRequested) {
            val downloadRoot = buildtoolsProject.layout.buildDirectory.dir(
                "sandbox-downloads/${requireNotNull(sandboxDownloadedRunId)}"
            ).get().asFile
            val candidatesRoot = buildtoolsProject.layout.buildDirectory.dir("sandbox-candidates").get().asFile
            val anchorPath = rootProject.projectDir.parentFile.resolve("tools/R2SandboxOccasion370.json")
            systemProperty("syriacplatform.sandbox.downloadRoot", downloadRoot.absolutePath)
            systemProperty("syriacplatform.sandbox.candidatesRoot", candidatesRoot.absolutePath)
            systemProperty("syriacplatform.sandbox.anchorPath", anchorPath.absolutePath)
            filter.includeTestsMatching("org.syriacplatform.content.library.RemoteRealOccasionArchiveTest.installDownloadedPrivateR2Candidate")
            testLogging.showStandardStreams = true
            outputs.upToDateWhen { false }
        } else if (sandboxCandidateRequested) {
            val candidateRoot = buildtoolsProject.layout.buildDirectory.dir(
                "sandbox-candidates/${requireNotNull(sandboxCandidateId)}"
            ).get().asFile
            systemProperty("syriacplatform.sandbox.candidateRoot", candidateRoot.absolutePath)
            systemProperty("syriacplatform.sandbox.candidateOccasion", requireNotNull(sandboxCandidateOccasion))
            filter.includeTestsMatching("org.syriacplatform.content.library.RemoteRealOccasionArchiveTest.prepareSinglePrivateUploadCandidate")
            testLogging.showStandardStreams = true
            outputs.upToDateWhen { false }
        } else if (remoteCatalogRequested) {
            filter.includeTestsMatching("org.syriacplatform.content.library.RemoteOccasionCatalogContractTest")
            filter.includeTestsMatching("org.syriacplatform.content.library.OccasionCommerceContractTest")
            filter.includeTestsMatching("org.syriacplatform.content.library.GooglePlayOccasionPurchaseContractTest")
            filter.includeTestsMatching("org.syriacplatform.content.library.GooglePlayOccasionPurchaseLifecycleTest")
            filter.includeTestsMatching("org.syriacplatform.content.library.AndroidOccasionCheckoutGuardTest")
            if (providers.gradleProperty("playBillingReadOnlyHostTest").orNull == "true" ||
                providers.gradleProperty("occasionCommerceCheckoutHostTest").orNull == "true") {
                filter.includeTestsMatching("org.syriacplatform.content.library.AndroidPlayReadOnlyBridgeTest")
            }
            if (providers.gradleProperty("occasionCommerceCheckoutHostTest").orNull == "true") {
                filter.includeTestsMatching("org.syriacplatform.content.library.NetworkFixtureReadinessTest")
                filter.includeTestsMatching("org.syriacplatform.content.library.NetworkFixtureMigrationTest")
                filter.includeTestsMatching("org.syriacplatform.content.library.AndroidRestoreIntegrityProviderTest")
            }
            filter.includeTestsMatching("org.syriacplatform.content.library.AuthenticatedOccasionEntitlementTest")
            filter.includeTestsMatching("org.syriacplatform.content.library.OccasionInstallationProofTest")
            filter.includeTestsMatching("org.syriacplatform.content.library.OccasionEntitlementCoordinatorTest")
            filter.includeTestsMatching("org.syriacplatform.content.library.AuthenticatedRemoteCatalogTest")
            filter.includeTestsMatching("org.syriacplatform.content.library.RemoteOccasionArchiveStagerTest")
            filter.includeTestsMatching("org.syriacplatform.content.library.RemoteOccasionHttpsGrantTest")
            filter.includeTestsMatching("org.syriacplatform.content.library.RemoteOccasionWorkerGrantContractTest")
            filter.includeTestsMatching("org.syriacplatform.content.library.RemoteOccasionWorkerTransportTest")
            filter.includeTestsMatching("org.syriacplatform.content.library.RemoteOccasionInstallerIntegrationTest")
            filter.includeTestsMatching("org.syriacplatform.content.library.PaidOccasionDownloadGrantTest")
            filter.includeTestsMatching("org.syriacplatform.content.library.AndroidOccasionCommerceBoundaryTest")
            filter.includeTestsMatching("org.syriacplatform.content.library.OccasionProductionRestoreWireTest")
            filter.includeTestsMatching("org.syriacplatform.content.library.OccasionProductionInstallationAdmissionTest")
            filter.includeTestsMatching("org.syriacplatform.content.library.ProductionOccasionOnlineAdmissionTest")
            filter.includeTestsMatching("org.syriacplatform.content.library.ProductionOccasionLocalProtectionTest")
            filter.includeTestsMatching("org.syriacplatform.content.library.ProductionOccasionInventoryReaderTest")
            filter.includeTestsMatching("org.syriacplatform.content.library.ProductionOccasionPriceReaderTest")
            filter.includeTestsMatching("org.syriacplatform.content.library.OccasionProductionCheckoutReadinessTest")
            filter.includeTestsMatching("org.syriacplatform.content.library.ProductionOccasionCheckoutTest")
            filter.includeTestsMatching("org.syriacplatform.content.library.InternalTestOccasionProtocolTest")
            filter.includeTestsMatching("org.syriacplatform.content.library.OccasionCommerceManagementTest")
            testLogging.showStandardStreams = true
            outputs.upToDateWhen { false }
        } else if (libraryRequested) {
            require(libraryOccasionA?.toLongOrNull()?.let { it > 0L } == true &&
                libraryOccasionB?.toLongOrNull()?.let { it > 0L } == true &&
                libraryOccasionA?.toLongOrNull() != libraryOccasionB?.toLongOrNull()) {
                "Specify two distinct positive library Occasion IDs."
            }
            systemProperty("syriacplatform.library.packageA", requireNotNull(libraryA))
            systemProperty("syriacplatform.library.packageB", requireNotNull(libraryB))
            systemProperty("syriacplatform.library.occasionA", requireNotNull(libraryOccasionA))
            systemProperty("syriacplatform.library.occasionB", requireNotNull(libraryOccasionB))
            filter.includeTestsMatching("org.syriacplatform.content.library.LocalOccasionLibraryTest")
            filter.includeTestsMatching("org.syriacplatform.content.library.InstalledOccasionRegistryTest")
            filter.includeTestsMatching("org.syriacplatform.content.library.LocalOccasionInstallerIntegrationTest")
            filter.includeTestsMatching("org.syriacplatform.content.library.LocalOccasionPackageIntegrationTest")
            if (remoteRealPackageRequested) {
                systemProperty("syriacplatform.library.remoteRealPackageTest", "true")
                filter.includeTestsMatching("org.syriacplatform.content.library.RemoteRealOccasionArchiveTest")
            }
            filter.includeTestsMatching("org.syriacplatform.content.runtime.LiturgicalNotationPagesTest")
            filter.includeTestsMatching("org.syriacplatform.content.runtime.RuntimeMediaLookupTest")
            filter.includeTestsMatching("org.syriacplatform.navigation.AppSessionStateTest")
            filter.includeTestsMatching("org.syriacplatform.audio.queue.PrayerPlaybackQueueBuilderTest")
            outputs.upToDateWhen { false }
            testLogging.showStandardStreams = true
        } else if (compareOld != null && compareNew != null) {
            systemProperty("syriacplatform.compare.old", compareOld)
            systemProperty("syriacplatform.compare.new", compareNew)
            filter.includeTestsMatching("org.syriacplatform.packagevalidation.StandalonePackageComparisonTest")
            outputs.upToDateWhen { false }
            testLogging.showStandardStreams = true
        } else if (auditPackageDir != null) {
            systemProperty("syriacplatform.audit.packageDir", auditPackageDir)
            filter.includeTestsMatching("org.syriacplatform.packagevalidation.StandalonePackageAuditTest")
            outputs.upToDateWhen { false }
            testLogging.showStandardStreams = true
        } else {
            dependsOn(
                buildtoolsProject.tasks.named("buildOccasionPreview")
            )
        }

        providers.gradleProperty("searchBenchmarkPackage").orNull?.let { path ->
            systemProperty("syriacplatform.search.benchmark.package", path)
            outputs.upToDateWhen { false }
            testLogging.showStandardStreams = true
        }

        systemProperty(
            "syriacplatform.test.occasionId",
            effectiveOccasionId
        )
    }
}

val developmentComposeResourcesDirectory =
    layout.buildDirectory.dir(
        "generated/developmentComposeResources"
    )

val prepareDevelopmentContentResources =
    tasks.register<Sync>(
        "prepareDevelopmentContentResources"
    ) {
        group = "syriacplatform"

        description =
            "Prepares the generated development content package " +
                    "as Compose Multiplatform resources."

        dependsOn(
            buildtoolsProject.tasks.named(
                "buildOccasionPreview"
            )
        )

        val occasionPreviewDirectory =
            buildtoolsProject.layout
                .buildDirectory
                .dir(
                    "generated/occasion-" +
                            "$effectiveOccasionId-preview"
                )

        from(
            layout.projectDirectory.dir(
                "src/commonMain/composeResources"
            )
        )

        from(
            occasionPreviewDirectory
        ) {
            into("files")
        }

        into(
            developmentComposeResourcesDirectory
        )
    }

compose.resources {
    packageOfResClass = "org.syriacplatform.resources"
    generateResClass = always

    if (developmentContentEnabled) {
        customDirectory(
            sourceSetName = "commonMain",
            directoryProvider =
                layout.dir(
                    prepareDevelopmentContentResources.map {
                        it.destinationDir
                    }
                )
        )
    }
}

