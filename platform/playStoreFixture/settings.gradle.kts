pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
    versionCatalogs {
        create("libs") { from(files("../gradle/libs.versions.toml")) }
    }
}
rootProject.name = "SyriacPlatformCommerceInternalFixture"

// Standalone build: no ordinary app, shared data/authority, or debug fixture.
require(providers.gradleProperty("playStoreFixtureBundle").orNull == "true" &&
    gradle.startParameter.taskNames.map { it.trimStart(':') } == listOf("app:bundleRelease")) {
    "Only the explicit standalone internal fixture :app:bundleRelease is allowed."
}
include(":app")
