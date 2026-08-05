package com.untangle.core.analytics.event.api

/**
 * Instrumentation seam. Features depend on this interface, never on a concrete backend; the
 * binding swaps per build type (debug → Firebase + logcat mirror, release → Firebase).
 *
 * GA4 wire limits are enforced by the implementations, not by call sites — see
 * `AnalyticsParams`. A malformed parameter therefore degrades to a dropped parameter instead
 * of a lost event.
 */
interface AnalyticsHelper {
    /**
     * [params] accepts String, Boolean and any Int/Long/Short/Byte/Float/Double. Boolean is sent
     * as `"true"`/`"false"` because GA4 has no boolean parameter type; null values are omitted so
     * nullable call sites need no branching.
     *
     * Any other type is dropped — pass an explicit wire value rather than a domain object
     * (`status.name` reads as a value, but renaming the symbol would silently redefine the
     * taxonomy).
     *
     * The default argument keeps parameterless call sites compiling unchanged.
     */
    fun logEvent(type: String, params: Map<String, Any?> = emptyMap())

    /** Null clears the id. Ties events to one user across sessions and devices. */
    fun setUserId(id: String?)

    /** Null clears the property. GA4 caps property names at 24 chars and values at 36. */
    fun setUserProperty(name: String, value: String?)
}
