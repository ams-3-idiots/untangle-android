plugins {
    id("untangle.android.library")
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.untangle.core.navigation"
}

dependencies {
    implementation(projects.core.model)

    // NavKey lives in navigation3-runtime; expose it so app/features can
    // reference the top-level destination keys.
    api(libs.androidx.navigation3.runtime)
    implementation(libs.kotlinx.serialization.json)
}
