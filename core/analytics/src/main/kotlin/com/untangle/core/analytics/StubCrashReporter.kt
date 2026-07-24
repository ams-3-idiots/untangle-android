package com.untangle.core.analytics

import android.util.Log
import javax.inject.Inject

/**
 * Debug-build [CrashReporter]: echoes reports to logcat only, keeping the production
 * Crashlytics dashboard clean.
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
