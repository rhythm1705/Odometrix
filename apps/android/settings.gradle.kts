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

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

rootProject.name = "Riviamigo"

include(":app")
include(":core:model")
include(":core:network")
include(":core:data")
include(":core:designsystem")
include(":core:charts")
include(":core:maps")
include(":feature:auth")
include(":feature:connect")
include(":feature:dashboards")
include(":feature:battery")
include(":feature:charging")
include(":feature:trips")
include(":feature:efficiency")
include(":feature:health")
include(":feature:ownership")
include(":feature:settings")
include(":feature:users")
include(":wear")
