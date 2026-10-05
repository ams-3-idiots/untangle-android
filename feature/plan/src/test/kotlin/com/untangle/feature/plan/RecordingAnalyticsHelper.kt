package com.untangle.feature.plan

import com.untangle.core.analytics.event.api.AnalyticsHelper

internal class RecordingAnalyticsHelper : AnalyticsHelper {

    val events = mutableListOf<Pair<String, Map<String, Any?>>>()

    override fun logEvent(type: String, params: Map<String, Any?>) {
        events += type to params
    }

    override fun setUserId(id: String?) = Unit

    override fun setUserProperty(name: String, value: String?) = Unit

    fun ofType(type: String): List<Map<String, Any?>> =
        events.filter { it.first == type }.map { it.second }

    fun single(type: String): Map<String, Any?> = ofType(type).single()
}
