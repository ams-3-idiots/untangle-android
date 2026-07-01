plugins {
    id("untangle.android.library")
    id("untangle.android.hilt")
}

android {
    namespace = "com.untangle.core.analytics"
}

dependencies {
    implementation(projects.core.model)

    // Firebase Analytics — encapsulated as `implementation` (not api) so it stays an internal
    // detail of core:analytics and never leaks transitively to feature modules.
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.analytics)
}
