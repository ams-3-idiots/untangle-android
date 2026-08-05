package com.untangle.core.analytics

interface AnalyticsHelper {
    /**
     * [params] carries String, Boolean and Int/Long/Short/Byte/Float/Double only; any other
     * type is dropped. Boolean goes out as `"true"`/`"false"` — GA4 has no boolean parameter
     * type. Null values are omitted.
     */
    fun logEvent(type: String, params: Map<String, Any?> = emptyMap())

    /** Null clears the id. */
    fun setUserId(id: String?)

    /** Null clears the property. */
    fun setUserProperty(name: String, value: String?)
}
