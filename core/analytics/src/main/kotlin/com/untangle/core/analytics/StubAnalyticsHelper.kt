package com.untangle.core.analytics

import android.util.Log
import javax.inject.Inject

/**
 * Debug-build [AnalyticsHelper]. Does not send anything to Firebase; it only
 * echoes events to logcat so developers get local visibility while keeping the
 * production Google Analytics property clean. Bound in the `debug` build type
 * (see src/debug AnalyticsModule).
 */
internal class StubAnalyticsHelper @Inject constructor() : AnalyticsHelper {
    override fun logEvent(type: String) {
        Log.d(TAG, "Received event: $type")
    }

    private companion object {
        const val TAG = "Analytics"
    }
}
