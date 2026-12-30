import java.nio.file.Files
import java.security.MessageDigest
import java.util.HexFormat

rootProject.name = "SyriacPlatform"
enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

pluginManagement {
    repositories {
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()
    }
}

include(":androidApp")
include(":shhimoApp")
include(":shared")

include(":buildtools")
project(":buildtools").projectDir = file("../buildtools")

// Real Occasions UI, isolated no-network/no-billing debug reader integration.
// Never combines with an author package, other fixture, upload or release.
providers.gradleProperty("occasionCommerceReaderIntegration").orNull?.let { flag ->
    require(flag == "true") { "Reader integration requires occasionCommerceReaderIntegration=true." }
    require(gradle.startParameter.taskNames.map { it.trimStart(':') } == listOf("androidApp:assembleDebug")) {
        "Reader integration requires exactly :androidApp:assembleDebug."
    }
    val conflicting = listOf("occasionReaderCompileCheck", "occasionId", "libraryPreviewOccasionIds", "libraryDurablePreview",
        "libraryManagementPreview", "remoteSandboxDevicePreview", "remoteSandboxCandidateRunId",
        "entitlementDeviceSandbox", "playBillingReadOnlyHostTest", "playBillingReadOnlyDevice",
        "occasionCommerceOfflineSandbox", "occasionCommerceCheckoutHostTest", "occasionCommerceNetworkSandbox",
        "occasionCommerceNetworkInternalRelease", "occasionCommerceNetworkAssets", "remoteCatalogContractTest",
        "remoteRealPackageTest", "libraryPackageA", "libraryPackageB", "libraryOccasionA", "libraryOccasionB",
        "auditPackageDir", "compareOldPackageDir", "compareNewPackageDir", "sandboxCandidateId",
        "sandboxCandidateOccasion", "sandboxDownloadedRunId", "searchBenchmarkPackage")
        .filter { providers.gradleProperty(it).isPresent }
    require(conflicting.isEmpty()) {
        "Reader integration refused conflicting property names: ${conflicting.joinToString(", ")}"
    }
    // A workstation may define the normal app debug keystore globally.
    // The isolated reader APK ignores it unconditionally (see androidApp).
}

// Explicit, offline-only entitlement diagnostics; never part of ordinary builds.
providers.gradleProperty("entitlementDeviceSandbox").orNull?.let { flag ->
    require(flag == "true" &&
        gradle.startParameter.taskNames.map { it.trimStart(':') } == listOf("entitlementSandbox:assembleDebug") &&
        listOf("occasionId", "libraryPreviewOccasionIds", "libraryDurablePreview", "libraryManagementPreview",
            "remoteSandboxDevicePreview", "remoteSandboxCandidateRunId", "remoteCatalogContractTest")
            .none { providers.gradleProperty(it).isPresent }) {
        "Entitlement sandbox requires only explicit :entitlementSandbox:assembleDebug with no content preview/test flags."
    }
    include(":entitlementSandbox")
}

// Compile/test-only Play adapter. Never permit a combined APK or publish task.
providers.gradleProperty("playBillingReadOnlyHostTest").orNull?.let { flag ->
    require(flag == "true" &&
        gradle.startParameter.taskNames.map { it.trimStart(':') } == listOf("shared:testAndroidHostTest") &&
        providers.gradleProperty("remoteCatalogContractTest").orNull == "true" &&
        listOf("occasionId", "libraryPreviewOccasionIds", "libraryDurablePreview", "libraryManagementPreview",
            "remoteSandboxDevicePreview", "remoteSandboxCandidateRunId", "entitlementDeviceSandbox",
            "remoteRealPackageTest", "libraryPackageA", "libraryPackageB", "libraryOccasionA", "libraryOccasionB",
            "auditPackageDir", "compareOldPackageDir", "compareNewPackageDir", "sandboxCandidateId",
            "sandboxCandidateOccasion", "sandboxDownloadedRunId", "searchBenchmarkPackage")
            .none { providers.gradleProperty(it).isPresent }) {
        "Play read-only adapter requires only explicit :shared:testAndroidHostTest and -PremoteCatalogContractTest=true."
    }
}

// Separate real-SDK read-only debug diagnostic; never a normal or release task.
providers.gradleProperty("playBillingReadOnlyDevice").orNull?.let { flag ->
    require(flag == "true" &&
        gradle.startParameter.taskNames.map { it.trimStart(':') } == listOf("playReadOnlySandbox:assembleDebug") &&
        listOf("playBillingReadOnlyHostTest", "remoteCatalogContractTest", "occasionId",
            "libraryPreviewOccasionIds", "libraryDurablePreview", "libraryManagementPreview",
            "remoteSandboxDevicePreview", "remoteSandboxCandidateRunId", "entitlementDeviceSandbox",
            "remoteRealPackageTest", "libraryPackageA", "libraryPackageB", "libraryOccasionA", "libraryOccasionB",
            "auditPackageDir", "compareOldPackageDir", "compareNewPackageDir", "sandboxCandidateId",
            "sandboxCandidateOccasion", "sandboxDownloadedRunId", "searchBenchmarkPackage")
            .none { providers.gradleProperty(it).isPresent }) {
        "Play device diagnostic requires only explicit :playReadOnlySandbox:assembleDebug."
    }
    include(":playReadOnlySandbox")
}


// Runnable offline commerce UI fixture. Only this separate APK can include
// its synthetic signed catalog. No author data, network or Play SDK modes.
providers.gradleProperty("occasionCommerceOfflineSandbox").orNull?.let { flag ->
    require(flag == "true" &&
        gradle.startParameter.taskNames.map { it.trimStart(':') } == listOf("commerceOfflineSandbox:assembleDebug") &&
        listOf("occasionId", "libraryPreviewOccasionIds", "libraryDurablePreview", "libraryManagementPreview",
            "remoteSandboxDevicePreview", "remoteSandboxCandidateRunId", "entitlementDeviceSandbox",
            "playBillingReadOnlyHostTest", "playBillingReadOnlyDevice", "remoteCatalogContractTest",
            "remoteRealPackageTest", "libraryPackageA", "libraryPackageB", "libraryOccasionA", "libraryOccasionB",
            "auditPackageDir", "compareOldPackageDir", "compareNewPackageDir", "sandboxCandidateId",
            "sandboxCandidateOccasion", "sandboxDownloadedRunId", "searchBenchmarkPackage")
            .none { providers.gradleProperty(it).isPresent }) {
        "Offline commerce fixture requires only explicit :commerceOfflineSandbox:assembleDebug."
    }
    include(":commerceOfflineSandbox")
}

// Compile/test the separate native checkout bridge, never an APK or publishing task.
providers.gradleProperty("occasionCommerceCheckoutHostTest").orNull?.let { flag ->
    require(flag == "true" &&
        gradle.startParameter.taskNames.map { it.trimStart(':') } == listOf("shared:testAndroidHostTest") &&
        providers.gradleProperty("remoteCatalogContractTest").orNull == "true" &&
        listOf("playBillingReadOnlyHostTest", "playBillingReadOnlyDevice", "occasionCommerceOfflineSandbox",
            "occasionId", "libraryPreviewOccasionIds", "libraryDurablePreview", "libraryManagementPreview",
            "remoteSandboxDevicePreview", "remoteSandboxCandidateRunId", "entitlementDeviceSandbox",
            "remoteRealPackageTest", "libraryPackageA", "libraryPackageB", "libraryOccasionA", "libraryOccasionB",
            "auditPackageDir", "compareOldPackageDir", "compareNewPackageDir", "sandboxCandidateId",
            "sandboxCandidateOccasion", "sandboxDownloadedRunId", "searchBenchmarkPackage")
            .none { providers.gradleProperty(it).isPresent }) {
        "Checkout bridge requires only explicit :shared:testAndroidHostTest and -PremoteCatalogContractTest=true."
    }
}

// Only the isolated debug APK or explicit internal test AAB may package operator-reviewed public fixture
// assets. Exact task and explicit out-of-repository input, no author data.
val networkInternalRelease = providers.gradleProperty("occasionCommerceNetworkInternalRelease").orNull
require(networkInternalRelease == null ||
    (networkInternalRelease == "true" && providers.gradleProperty("occasionCommerceNetworkSandbox").orNull == "true")) {
    "Internal network release must be explicitly enabled with the sandbox flag."
}
val restoreSdkFlag = providers.gradleProperty("occasionCommerceRestoreSdk").orNull
require(restoreSdkFlag == null || (restoreSdkFlag == "true" && networkInternalRelease == "true" &&
    providers.gradleProperty("occasionCommerceNetworkSandbox").orNull == "true")) {
    "Restore v4 requires only the isolated internal release."
}
providers.gradleProperty("occasionCommerceNetworkSandbox").orNull?.let { flag ->
    val expectedTask = if (networkInternalRelease == "true") "commerceNetworkSandbox:bundleRelease"
        else "commerceNetworkSandbox:assembleDebug"
    require(flag == "true" &&
        gradle.startParameter.taskNames.map { it.trimStart(':') } == listOf(expectedTask) &&
        providers.gradleProperty("occasionCommerceNetworkAssets").isPresent &&
        listOf("occasionCommerceOfflineSandbox", "occasionCommerceCheckoutHostTest", "playBillingReadOnlyHostTest",
            "playBillingReadOnlyDevice", "remoteCatalogContractTest", "occasionId", "libraryPreviewOccasionIds",
            "libraryDurablePreview", "libraryManagementPreview", "remoteSandboxDevicePreview", "remoteSandboxCandidateRunId",
            "entitlementDeviceSandbox", "remoteRealPackageTest", "libraryPackageA", "libraryPackageB",
            "libraryOccasionA", "libraryOccasionB", "auditPackageDir", "compareOldPackageDir", "compareNewPackageDir",
            "sandboxCandidateId", "sandboxCandidateOccasion", "sandboxDownloadedRunId", "searchBenchmarkPackage")
            .none { providers.gradleProperty(it).isPresent }) {
        "Network commerce fixture requires the exact isolated debug or internal bundle task and public fixture assets."
    }
    include(":commerceNetworkSandbox")
}
require(!providers.gradleProperty("occasionCommerceNetworkAssets").isPresent ||
    providers.gradleProperty("occasionCommerceNetworkSandbox").orNull == "true") {
    "Network fixture assets are not ordinary app inputs."
}

// Publication drafts are host-only, never combined with an APK, release or other fixture.
val publicationDraftRun = providers.gradleProperty("publicationDraftRunId").orNull
val publicationDraftSource = providers.gradleProperty("publicationDraftSourceRoot").orNull
require(publicationDraftSource == null || publicationDraftRun != null) {
    "Publication source root is only valid for a draft build."
}
if (publicationDraftRun != null) {
    val requested = gradle.startParameter.taskNames.map { it.trimStart(':') }
    require(publicationDraftRun.matches(Regex("[0-9a-f]{32}")) &&
        ((requested == listOf("buildtools:buildOccasionPublicationDrafts") && !publicationDraftSource.isNullOrBlank()) ||
            (requested == listOf("shared:testAndroidHostTest") && publicationDraftSource == null))) {
        "Publication drafts require only their explicit build or archive host-test task."
    }
    val conflicts = listOf("occasionId", "occasionReaderCompileCheck", "occasionCommerceReaderIntegration",
        "libraryPreviewOccasionIds", "libraryDurablePreview", "libraryManagementPreview", "remoteSandboxDevicePreview",
        "remoteSandboxCandidateRunId", "entitlementDeviceSandbox", "playBillingReadOnlyHostTest", "playBillingReadOnlyDevice",
        "occasionCommerceOfflineSandbox", "occasionCommerceCheckoutHostTest", "occasionCommerceNetworkSandbox",
        "occasionCommerceNetworkInternalRelease", "occasionCommerceNetworkAssets", "remoteCatalogContractTest",
        "remoteRealPackageTest", "libraryPackageA", "libraryPackageB", "libraryOccasionA", "libraryOccasionB",
        "auditPackageDir", "compareOldPackageDir", "compareNewPackageDir", "sandboxCandidateId", "sandboxCandidateOccasion",
        "sandboxDownloadedRunId", "searchBenchmarkPackage").filter { providers.gradleProperty(it).isPresent }
    require(conflicts.isEmpty()) { "Publication draft refused conflicting property names: ${conflicts.joinToString(", ")}" }
}

// Real-app production internal candidate: exact compile or unsigned AAB only.
val productionCompileFlag = providers.gradleProperty("occasionProductionCompileCheck").orNull
val productionBundleFlag = providers.gradleProperty("occasionProductionInternalBundle").orNull
val firstFreeLibraryCompileFlag = providers.gradleProperty("occasionProductionFreeLibraryCompileCheck").orNull
val firstFreeLibraryBundleFlag = providers.gradleProperty("occasionProductionFreeLibraryInternalBundle").orNull
// V5 is the same Play application, with the accepted reader UI and exactly
// one explicitly staged visual asset. Prior modes keep their original identity.
val firstFreeLibraryUiFlag = providers.gradleProperty("occasionProductionFreeLibraryUiInternalBundle").orNull
val parchmentSha = providers.gradleProperty("occasionProductionParchmentSha256").orNull
// V6 adds the manifest BILLING permission for real Play product registration.
// It inherits all the V5 held-bundle restrictions and exact accepted visual asset.
val billingInternalFlag = providers.gradleProperty("occasionProductionBillingInternalBundle").orNull
require(billingInternalFlag == null || (billingInternalFlag == "true" &&
    firstFreeLibraryUiFlag == "true" &&
    parchmentSha == "a892d6a9928ce3f250ed2254619caf5e10b4d93492259c7a503b070a56d4dd89")) {
    "V6 requires the guarded V5 unsigned-bundle mode and exact accepted parchment."
}
require(firstFreeLibraryUiFlag == null || (firstFreeLibraryUiFlag == "true" &&
    firstFreeLibraryBundleFlag == "true" && productionBundleFlag == "true" &&
    firstFreeLibraryCompileFlag == null && productionCompileFlag == null &&
    gradle.startParameter.taskNames.map { it.trimStart(':') } == listOf("androidApp:bundleRelease") &&
    parchmentSha?.matches(Regex("[a-f0-9]{64}")) == true &&
    parchmentSha?.startsWith("a892d6a9928ce3f250ed2254619caf5e10b4d93492259c7") == true)) {
    "V5 requires the exact guarded unsigned bundle and approved parchment SHA-256."
}
require(firstFreeLibraryUiFlag != null || parchmentSha == null) {
    "Parchment pin is only valid for the V5 held internal bundle."
}
if (firstFreeLibraryUiFlag == "true") {
    val parchment = rootDir.resolve("androidApp/build/held-v5-ui-assets/shhimo-parchment.jpg")
    require(parchment.isFile && !Files.isSymbolicLink(parchment.toPath()) &&
        parchment.length() == 404122L &&
        HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(parchment.readBytes())) == parchmentSha) {
        "Exactly the accepted original parchment image is required for V5."
    }
}
require(firstFreeLibraryBundleFlag == null || (firstFreeLibraryBundleFlag == "true" &&
    firstFreeLibraryCompileFlag == null && productionBundleFlag == "true" && productionCompileFlag == null &&
    gradle.startParameter.taskNames.map { it.trimStart(':') } == listOf("androidApp:bundleRelease"))) {
    "First free library V4 requires exactly its held unsigned internal bundle task."
}
require(firstFreeLibraryCompileFlag == null || (firstFreeLibraryCompileFlag == "true" &&
    productionCompileFlag == "true" && productionBundleFlag == null &&
    gradle.startParameter.taskNames.map { it.trimStart(':') } == listOf("androidApp:compileReleaseKotlin"))) {
    "First free library compile check requires exactly its guarded compile task."
}
if (productionCompileFlag != null || productionBundleFlag != null) {
    val compileOnly = productionCompileFlag == "true" && productionBundleFlag == null
    val bundleOnly = productionBundleFlag == "true" && productionCompileFlag == null
    val requested = gradle.startParameter.taskNames.map { it.trimStart(':') }
    val conflicts = listOf("occasionId", "occasionReaderCompileCheck", "occasionCommerceReaderIntegration",
        "libraryPreviewOccasionIds", "libraryDurablePreview", "libraryManagementPreview",
        "remoteSandboxDevicePreview", "remoteSandboxCandidateRunId", "entitlementDeviceSandbox",
        "playBillingReadOnlyHostTest", "playBillingReadOnlyDevice", "occasionCommerceOfflineSandbox",
        "occasionCommerceCheckoutHostTest", "occasionCommerceNetworkSandbox", "occasionCommerceNetworkInternalRelease",
        "occasionCommerceNetworkAssets", "occasionCommerceRestoreSdk", "remoteCatalogContractTest", "remoteRealPackageTest",
        "libraryPackageA", "libraryPackageB", "libraryOccasionA", "libraryOccasionB", "auditPackageDir",
        "compareOldPackageDir", "compareNewPackageDir", "sandboxCandidateId", "sandboxCandidateOccasion",
        "sandboxDownloadedRunId", "searchBenchmarkPackage", "publicationDraftRunId", "publicationDraftSourceRoot",
        "mediaLibraryRoot").filter { providers.gradleProperty(it).isPresent }
    require(conflicts.isEmpty() &&
        ((compileOnly && requested == listOf("androidApp:compileReleaseKotlin")) ||
         (bundleOnly && requested == listOf("androidApp:bundleRelease")))) {
        "Production Occasions requires exactly its guarded compile or unsigned internal bundle task, without author/fixture properties."
    }
    if (bundleOnly) {
        val signingProperties = listOf("android.injected.signing.store.file", "android.injected.signing.store.password",
            "android.injected.signing.key.alias", "android.injected.signing.key.password", "android.injected.signing.store.type")
        require(signingProperties.none { providers.gradleProperty(it).isPresent } &&
            gradle.startParameter.projectProperties.keys.none { it.startsWith("android.injected.signing.") }) {
            "Internal AAB must be unsigned; injected signing is refused."
        }
    }
}
