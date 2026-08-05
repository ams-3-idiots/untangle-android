package com.untangle.core.analytics.event.impl

import android.os.Bundle
import com.google.firebase.analytics.FirebaseAnalytics
import com.untangle.core.analytics.event.api.AnalyticsHelper
import javax.inject.Inject

/**
 * Real [AnalyticsHelper] backed by Firebase Analytics. Bound directly in `release`, and wrapped
 * by `DebugAnalyticsHelper` in `debug` so DebugView can verify the taxonomy before ship.
 *
 * Normalization warnings are dropped here: they exist to catch taxonomy mistakes during
 * development, and the debug mirror is where a developer can actually read them.
 */
internal class FirebaseAnalyticsHelper @Inject constructor(
    private val firebaseAnalytics: FirebaseAnalytics,
) : AnalyticsHelper {
    override fun logEvent(type: String, params: Map<String, Any?>) {
        firebaseAnalytics.logEvent(type, AnalyticsParams.normalize(type, params).params.toBundle())
    }

    override fun setUserId(id: String?) {
        firebaseAnalytics.setUserId(id)
    }

    override fun setUserProperty(name: String, value: String?) {
        val normalized = AnalyticsParams.normalizeUserProperty(name, value)
        firebaseAnalytics.setUserProperty(normalized.name, normalized.value)
    }

    private fun Map<String, AnalyticsValue>.toBundle(): Bundle? {
        if (isEmpty()) return null
        return Bundle(size).apply {
            forEach { (name, value) ->
                when (value) {
                    is AnalyticsValue.Text -> putString(name, value.value)
                    is AnalyticsValue.Num -> putLong(name, value.value)
                    is AnalyticsValue.Real -> putDouble(name, value.value)
                }
            }
        }
    }
}
