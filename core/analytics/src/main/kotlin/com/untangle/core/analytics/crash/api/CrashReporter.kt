package com.untangle.core.analytics.crash.api

/**
 * Non-fatal crash reporting seam; the binding swaps per build type (debug → Stub logcat,
 * release → Firebase). Fatal crashes are captured automatically by the Crashlytics plugin
 * wired at the app build level — this seam is only for failures the app survives but we
 * still want to know about, reported deliberately via [recordException]. [log] leaves
 * breadcrumbs attached to the next report.
 */
interface CrashReporter {
    fun recordException(throwable: Throwable)
    fun log(message: String)
}
