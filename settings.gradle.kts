pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
}
rootProject.name = "kinetic"

// Project paths stay flat (":data-local", ":feature-today", …) so dependency declarations read the same;
// the directories are grouped by layer.
fun module(path: String, dir: String) {
    include(path)
    project(path).projectDir = file(dir)
}

include(":app")

module(":core-model", "core/model")
module(":analytics", "core/analytics")
module(":designsystem", "core/designsystem")

module(":data-health", "data/health")
module(":data-ble", "data/ble")
module(":data-calendar", "data/calendar")
module(":data-food", "data/food")
module(":data-local", "data/local")

module(":feature-today", "feature/today")
module(":feature-explore", "feature/explore")
module(":feature-log", "feature/log")
module(":feature-system", "feature/system")
