plugins {
    id("untangle.android.library")
    id("untangle.android.hilt")
}

android {
    namespace = "com.untangle.core.analytics"
}

dependencies {
    // Firebase Analytics + Crashlytics — both encapsulated as `implementation` (not api) so they
    // stay internal details of core:analytics and never leak transitively to feature modules.
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.analytics)
    implementation(libs.firebase.crashlytics)

    // Unit test harness [test/unit-test-harness]. AnalyticsParams is kept free of android.*
    // precisely so the GA4 wire rules test as pure functions — no Robolectric needed.
    testImplementation(libs.junit)
    testImplementation(libs.truth)
}
