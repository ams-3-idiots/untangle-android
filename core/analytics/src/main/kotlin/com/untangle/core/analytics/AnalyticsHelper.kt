package com.untangle.core.analytics

/**
 * Instrumentation seam. Features depend on this interface, never on a concrete
 * analytics backend. The binding is swapped per build type (see AnalyticsModule
 * in src/debug and src/release): debug -> Stub (logcat only), release -> Firebase.
 *
 * NOTE (out of scope for this setup pass): this signature is intentionally kept
 * minimal at [logEvent] taking a raw event `type`. It should later be expanded to
 * `logEvent(event: AnalyticsEvent)` carrying typed params (NIA-style
 * AnalyticsEvent/Param/Types/ParamKeys) so the North Star events (task breakdown,
 * priority reorder) can attach dimensions.
 *
 * Firebase event-name constraints to honor once real event constants land:
 *  - length <= 40 characters
 *  - alphanumeric + underscore only
 *  - must start with a letter
 *  - reserved prefixes (not allowed for custom events): `firebase_`, `google_`, `ga_`
 */
interface AnalyticsHelper {
    fun logEvent(type: String)
}
