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
include(":core:cache")
include(":core:speech")

include(":feature:login:api")
include(":feature:login:impl")
include(":feature:chat:api")
include(":feature:chat:impl")
include(":feature:todo:api")
include(":feature:todo:impl")
include(":feature:settings:api")
include(":feature:settings:impl")
include(":feature:notification")
include(":feature:notice:api")
include(":feature:notice:impl")
include(":feature:timer:api")
include(":feature:timer:impl")
include(":feature:widget")
include(":feature:plan:api")
include(":feature:plan:impl")
include(":feature:splash:api")
include(":feature:splash:impl")

include(":sync")

include(":baselineprofile")
