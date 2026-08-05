package com.untangle.core.analytics

/** Public because core:ui constructs it as the default value of `LocalAnalyticsHelper`. */
class NoOpAnalyticsHelper : AnalyticsHelper {
    override fun logEvent(type: String, params: Map<String, Any?>) = Unit

    override fun setUserId(id: String?) = Unit

    override fun setUserProperty(name: String, value: String?) = Unit
}
