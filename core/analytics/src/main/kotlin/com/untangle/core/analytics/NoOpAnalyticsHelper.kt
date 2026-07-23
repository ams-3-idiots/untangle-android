package com.untangle.core.analytics

import javax.inject.Inject

internal class NoOpAnalyticsHelper @Inject constructor() : AnalyticsHelper {
    override fun logEvent(type: String) {
        // no-op
    }
}
