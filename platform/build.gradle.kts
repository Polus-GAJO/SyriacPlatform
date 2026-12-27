plugins {
    // this is necessary to avoid the plugins to be loaded multiple times
    // in each subproject's classloader
    alias(libs.plugins.androidApplication) apply false
    alias(libs.plugins.androidMultiplatformLibrary) apply false
    alias(libs.plugins.composeMultiplatform) apply false
    alias(libs.plugins.composeCompiler) apply false
    alias(libs.plugins.kotlinMultiplatform) apply false
    alias(libs.plugins.kotlinJvm) apply false
}

// Isolate reader-integration resources, intermediates and debug APK.
if (providers.gradleProperty("occasionCommerceReaderIntegration").orNull == "true") {
    val readerRoot = layout.buildDirectory.dir("commerce-reader-integration")
    for (module in listOf("shared", "androidApp")) {
        project(":$module").layout.buildDirectory.set(readerRoot.map { it.dir(module) })
    }
}

// The separate, opt-in R2 device APK must not reuse either module's normal
// generated Compose resources, merged assets, intermediates or APK outputs.
// Configure before subproject plugins/tasks capture their build directories.
// Keep buildtools untouched: it holds the approved retained source candidate.
if (providers.gradleProperty("remoteSandboxDevicePreview").orNull == "true") {
    val sandboxBuildRoot = layout.buildDirectory.dir("r2-device-sandbox")
    for (module in listOf("shared", "androidApp")) {
        project(":$module").layout.buildDirectory.set(sandboxBuildRoot.map { it.dir(module) })
    }
}

if (providers.gradleProperty("entitlementDeviceSandbox").orNull == "true") {
    val sandboxBuildRoot = layout.buildDirectory.dir("entitlement-device-sandbox")
    for (module in listOf("shared", "entitlementSandbox")) {
        project(":$module").layout.buildDirectory.set(sandboxBuildRoot.map { it.dir(module) })
    }
}

// Keep the opt-in Billing dependency/classes and host-test outputs separate.
if (providers.gradleProperty("playBillingReadOnlyHostTest").orNull == "true") {
    project(":shared").layout.buildDirectory.set(layout.buildDirectory.dir("play-read-only-host/shared"))
}

if (providers.gradleProperty("playBillingReadOnlyDevice").orNull == "true") {
    val diagnosticRoot = layout.buildDirectory.dir("play-read-only-device")
    for (module in listOf("shared", "playReadOnlySandbox")) {
        project(":$module").layout.buildDirectory.set(diagnosticRoot.map { it.dir(module) })
    }
}


if (providers.gradleProperty("occasionCommerceOfflineSandbox").orNull == "true") {
    val sandboxBuildRoot = layout.buildDirectory.dir("commerce-offline-sandbox")
    for (module in listOf("shared", "commerceOfflineSandbox")) {
        project(":$module").layout.buildDirectory.set(sandboxBuildRoot.map { it.dir(module) })
    }
}

// Checkout SDK classes must not leak into ordinary, offline or read-only outputs.
if (providers.gradleProperty("occasionCommerceCheckoutHostTest").orNull == "true") {
    project(":shared").layout.buildDirectory.set(layout.buildDirectory.dir("commerce-checkout-host/shared"))
}

if (providers.gradleProperty("occasionCommerceNetworkSandbox").orNull == "true") {
    val directory = when {
        providers.gradleProperty("occasionCommerceRestoreSdk").orNull == "true" -> "commerce-network-internal-v4"
        providers.gradleProperty("occasionCommerceNetworkInternalRelease").orNull == "true" -> "commerce-network-internal-v3"
        else -> "commerce-network-sandbox"
    }
    val sandboxBuildRoot = layout.buildDirectory.dir(directory)
    for (module in listOf("shared", "commerceNetworkSandbox")) {
        project(":$module").layout.buildDirectory.set(sandboxBuildRoot.map { it.dir(module) })
    }
}

