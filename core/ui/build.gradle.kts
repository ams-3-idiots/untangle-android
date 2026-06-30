plugins {
    id("untangle.android.library.compose")
}

android {
    namespace = "com.untangle.core.ui"
}

dependencies {
    implementation(projects.core.model)
    implementation(projects.core.common)
    implementation(projects.core.designsystem)

    // JankStats: declared `api` so JankStats / PerformanceMetricsState types and the
    // Compose jank-tracking extensions (TrackScrollJank, rememberMetricsStateHolder)
    // are transitively visible to every consumer of core:ui (features + app).
    api(libs.androidx.metrics.performance)
}
