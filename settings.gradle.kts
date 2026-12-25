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

rootProject.name = "MyGenshin"

include(":app")
include(":core:model")
include(":core:designsystem")
include(":core:ui")
include(":core:database")
include(":core:network")
include(":core:ptc")
include(":core:genui")
include(":feature:today")
include(":feature:box")
include(":feature:wiki")
include(":feature:assistant")
include(":feature:profile")
