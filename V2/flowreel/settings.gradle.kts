pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

@Suppress("UnstableApiUsage")
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "Flowreel"

include(":app")
include(":core:common")
include(":core:model")
include(":core:designsystem")
include(":core:database")
include(":core:network")
include(":core:data")
include(":core:player")
include(":core:ui")
include(":core:download")
include(":feature:home")
include(":feature:search")
include(":feature:watch")
include(":feature:library")
include(":feature:downloads")
include(":feature:settings")
include(":feature:profile")
include(":feature:subscriptions")

// Added in later phases (Section 60 of the build plan):
