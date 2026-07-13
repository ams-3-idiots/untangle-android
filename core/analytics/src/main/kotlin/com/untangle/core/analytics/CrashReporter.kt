package com.untangle.core.analytics

/**
 * Non-fatal crash reporting seam. Features depend on this interface, never on a
 * concrete backend. The binding is swapped per build type (see CrashReporterModule
 * in src/debug and src/release): debug -> Stub (logcat only), release -> Firebase.
 *
 * Fatal crashes (uncaught exceptions that kill the app) are captured automatically
 * by the Crashlytics SDK once the plugin is wired at the app build level — no code
 * here is involved in that path. This seam is for the complementary case: failures
 * the app survives but that we still want to know about (e.g. an unexpected AI
 * response failure), reported deliberately via [recordException]. [log] leaves
 * breadcrumbs that get attached to the next report.
 */
interface CrashReporter {
    fun recordException(throwable: Throwable)
    fun log(message: String)
}
