// Top-level build file. Plugins are declared here (apply false) so that their
// implementations are on the build classpath and convention plugins in
// build-logic can apply them by id. gradle-architect owns this file.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
    alias(libs.plugins.room) apply false
    alias(libs.plugins.google.services) apply false
    // Crashlytics Gradle plugin — classpath registration only (apply false); applied to :app.
    alias(libs.plugins.firebase.crashlytics) apply false
    // Performance Monitoring Gradle plugin — classpath registration only (apply false); applied
    // to :app, where it ASM-instruments classes for the automatic app-start/HTTP traces.
    alias(libs.plugins.firebase.perf) apply false
    // Baseline Profile / Macrobenchmark [TEA-252]: com.android.test ships inside the AGP
    // artifact but needs its own version marker resolved here for :baselineprofile's
    // versioned alias request to succeed.
    alias(libs.plugins.android.test) apply false
    alias(libs.plugins.androidx.baselineprofile) apply false
}
