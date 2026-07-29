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

    // Analytics seam: `api` because the Compose instrumentation extensions living here
    // (LocalAnalyticsHelper, TrackScreenViewEvent) put AnalyticsHelper in core:ui's public
    // signatures. :app declares no direct core:analytics coordinate, so this transitive
    // exposure is what lets the composition root provide LocalAnalyticsHelper.
    api(projects.core.analytics)

    // JankStats: declared `api` so JankStats / PerformanceMetricsState types and the
    // Compose jank-tracking extensions (TrackScrollJank, rememberMetricsStateHolder)
    // are transitively visible to every consumer of core:ui (features + app).
    api(libs.androidx.metrics.performance)
}
