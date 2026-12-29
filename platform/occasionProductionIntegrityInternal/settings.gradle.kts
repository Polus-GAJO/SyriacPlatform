// Standalone build: neither shared/author data nor the normal Android app is included.
rootProject.name = "occasionProductionIntegrityInternal"
pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
    versionCatalogs { create("libs") { from(files("../gradle/libs.versions.toml")) } }
}
require(gradle.startParameter.taskNames == listOf(":bundleRelease") &&
    gradle.startParameter.projectProperties == mapOf("occasionProductionIntegrityInternalCandidate" to "held-v2")) {
    "Only the explicit held unsigned integrity diagnostic task is permitted."
}
require(!gradle.startParameter.isConfigurationCacheRequested &&
    !gradle.startParameter.isBuildCacheEnabled && gradle.startParameter.isRerunTasks) {
    "Use --no-configuration-cache --no-build-cache --rerun-tasks."
}
val forbidden = listOf("android.injected.signing.store.file", "android.injected.signing.store.password",
    "android.injected.signing.key.alias", "android.injected.signing.key.password",
    "occasionId", "libraryPreviewOccasionIds", "remoteSandboxDevicePreview",
    "occasionCommerceNetworkSandbox", "occasionProductionCompileCheck", "mediaLibraryRoot",
    "publicationDraftRunId", "publicationDraftSourceRoot")
require(forbidden.none { providers.gradleProperty(it).isPresent }) {
    "Signing injection and author/fixture/ordinary-app properties are forbidden."
}
