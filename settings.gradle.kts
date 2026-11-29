pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
}
rootProject.name = "kinetic"
include(":app", ":core-model", ":analytics", ":data-health", ":data-local", ":designsystem", ":feature-system", ":feature-today", ":feature-log", ":feature-explore", ":data-calendar", ":data-food", ":data-ble")
