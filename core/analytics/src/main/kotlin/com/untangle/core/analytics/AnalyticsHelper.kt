package com.untangle.core.analytics

/**
 * Instrumentation seam. Features depend on this interface, never on a concrete
 * analytics backend. The default binding is a no-op.
 */
interface AnalyticsHelper {
    fun logEvent(type: String)
}
