plugins {
    id("untangle.android.library.compose")
    // Hilt: the aggregating JankReporter (jank/ package) is an @Singleton with
    // build-type @Binds sinks (src/debug=logcat, src/release=no-op seam) [TEA-251].
    id("untangle.android.hilt")
}

android {
    namespace = "com.untangle.core.ui"
}

dependencies {
    implementation(projects.core.common)
    implementation(projects.core.designsystem)

    // JankStats: declared `api` so JankStats / PerformanceMetricsState types and the
    // Compose jank-tracking extensions (TrackScrollJank, rememberMetricsStateHolder)
    // are transitively visible to every consumer of core:ui (features + app).
    api(libs.androidx.metrics.performance)
}
