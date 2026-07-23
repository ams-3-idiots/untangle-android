package com.untangle.core.analytics

import android.util.Log
import javax.inject.Inject

/**
 * Debug-build [AnalyticsHelper]: echoes events to logcat only, keeping the production
 * Google Analytics property clean.
 */
internal class StubAnalyticsHelper @Inject constructor() : AnalyticsHelper {
    override fun logEvent(type: String) {
        Log.d(TAG, "Received event: $type")
    }

    private companion object {
        const val TAG = "Analytics"
    }
}
