pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "EVO"

include(":app")
include(":core:model")
include(":core:navigation")
include(":core:privacy")
include(":core:blocker")
include(":core:tabs")
include(":core:dns")
include(":core:reader")
include(":core:backup")
include(":core:downloads")
include(":core:engine")
include(":core:data")
include(":core:designsystem")
include(":baselineprofile")
