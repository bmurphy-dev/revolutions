pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
}
rootProject.name = "Revolutions"

// The Android client and the shared Kotlin core (#20, #35). The core is also used by the
// Revolutions server, which lives in a separate private repository.
include(":app")
include(":core")
