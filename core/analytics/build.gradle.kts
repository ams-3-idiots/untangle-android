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

    // Unit test harness [test/unit-test-harness]. Test sources are added separately.
    // TtiTracker takes its clock as a constructor seam, so its tests never touch
    // SystemClock — plain JVM junit + truth is enough (no Robolectric).
    testImplementation(libs.junit)
    testImplementation(libs.truth)
}
