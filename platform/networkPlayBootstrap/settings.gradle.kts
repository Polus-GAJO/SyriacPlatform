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
rootProject.name = "SyriacNetworkPlayBootstrap"
require(providers.gradleProperty("networkPlayBootstrap").orNull == "true" &&
    gradle.startParameter.taskNames.map { it.trimStart(':') } == listOf("app:bundleRelease")) {
    "Only explicit :app:bundleRelease for internal registration is allowed."
}
include(":app")
