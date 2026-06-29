package com.untangle.core.analytics

import javax.inject.Inject

/**
 * No-op default implementation. Swap the Hilt binding to plug in a real backend.
 */
internal class NoOpAnalyticsHelper @Inject constructor() : AnalyticsHelper {
    override fun logEvent(type: String) {
        // no-op
    }
}
