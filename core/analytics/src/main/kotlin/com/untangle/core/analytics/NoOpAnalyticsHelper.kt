package com.untangle.core.analytics

/**
 * Discards everything. Deliberately not a Hilt binding: it is the default value of
 * `LocalAnalyticsHelper` in core:ui, so previews and tests compose without a backend.
 *
 * Public because that construction happens in another module.
 */
class NoOpAnalyticsHelper : AnalyticsHelper {
    override fun logEvent(type: String, params: Map<String, Any?>) = Unit

    override fun setUserId(id: String?) = Unit

    override fun setUserProperty(name: String, value: String?) = Unit
}
