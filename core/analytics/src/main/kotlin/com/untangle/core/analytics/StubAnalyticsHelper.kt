package com.untangle.core.analytics

import android.util.Log
import javax.inject.Inject

/**
 * Logcat-only [AnalyticsHelper]. Prints the **normalized** payload, so the line shows what the
 * Bundle would carry rather than what the call site passed; it is also the only place
 * [AnalyticsParams] warnings (dropped or truncated values) surface.
 *
 * Not bound on its own — [DebugAnalyticsHelper] composes it with the Firebase sink.
 */
internal class StubAnalyticsHelper @Inject constructor() : AnalyticsHelper {
    override fun logEvent(type: String, params: Map<String, Any?>) {
        val normalized = AnalyticsParams.normalize(type, params)
        Log.d(TAG, "event $type ${normalized.params.render()}")
        normalized.warnings.forEach { Log.w(TAG, it) }
    }

    override fun setUserId(id: String?) {
        Log.d(TAG, "userId = $id")
    }

    override fun setUserProperty(name: String, value: String?) {
        val normalized = AnalyticsParams.normalizeUserProperty(name, value)
        Log.d(TAG, "userProperty $name = ${normalized.value}")
        normalized.warnings.forEach { Log.w(TAG, it) }
    }

    private companion object {
        const val TAG = "Analytics"
    }
}
