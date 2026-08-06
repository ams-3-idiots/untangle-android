package com.untangle.core.analytics.crash.api

/**
 * Fatal crashes are captured automatically by the Crashlytics plugin wired at the app build
 * level; this seam is for failures the app survives.
 */
interface CrashReporter {
    fun recordException(throwable: Throwable)
    fun log(message: String)
}
