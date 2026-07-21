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
    }
}

enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

rootProject.name = "Untangle"

include(":app")

include(":core:common")
include(":core:designsystem")
include(":core:ui")
include(":core:navigation")
include(":core:analytics")
include(":core:datastore")
include(":core:database")
include(":core:network")

include(":feature:login")
include(":feature:onboarding")
include(":feature:chat")
include(":feature:todo")
include(":feature:settings")

// Instrumentation module OUTSIDE the product graph (app → feature → core) [TEA-252]:
// com.android.test module that instruments :app via targetProjectPath — app does not depend on it
// (the app's "baselineProfile"(...) configuration only consumes the generated profile artifact).
include(":baselineprofile")
