pluginManagement {
    includeBuild("build-logic")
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
        maven {
            url = uri("https://sdk-download.airbridge.io/maven")
            content { includeGroup("io.airbridge") }
        }
    }
}

enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

rootProject.name = "Untangle"

include(":app")

include(":core:common")
include(":core:designsystem")
include(":core:ui")
include(":core:navigation")
include(":core:deeplink")
include(":core:analytics")
include(":core:datastore")
include(":core:database")
include(":core:network")
include(":core:auth")

include(":feature:login")
include(":feature:chat")
include(":feature:todo")
include(":feature:settings")
include(":feature:notification")
include(":feature:notice")
include(":feature:timer")
include(":feature:widget")
include(":feature:plan")
include(":feature:splash")

include(":sync")

include(":baselineprofile")
