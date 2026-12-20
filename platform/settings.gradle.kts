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
