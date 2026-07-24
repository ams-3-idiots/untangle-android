package com.untangle.core.analytics

/**
 * Instrumentation seam. Features depend on this interface, never on a concrete backend; the
 * binding swaps per build type (debug → Stub logcat, release → Firebase). Signature is
 * intentionally minimal — planned `logEvent(AnalyticsEvent)` typed expansion and the Firebase
 * event-name constraints are documented in core/analytics/CLAUDE.md.
 */
interface AnalyticsHelper {
    fun logEvent(type: String)
}
