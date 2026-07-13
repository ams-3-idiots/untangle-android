package com.untangle.core.analytics

import android.util.Log
import javax.inject.Inject

/**
 * Debug-build [CrashReporter]. Does not touch Firebase; it only echoes reports to
 * logcat so developers get local visibility while keeping the production
 * Crashlytics dashboard clean. Bound in the `debug` build type (see src/debug
 * CrashReporterModule).
 */
internal class StubCrashReporter @Inject constructor() : CrashReporter {
    override fun recordException(throwable: Throwable) {
        Log.d(TAG, "recordException: $throwable")
    }

    override fun log(message: String) {
        Log.d(TAG, "log: $message")
    }

    private companion object {
        const val TAG = "CrashReporter"
    }
}
