package com.untangle.core.analytics.event.impl

import com.untangle.core.analytics.event.api.AnalyticsHelper
import javax.inject.Inject

/**
 * Debug [AnalyticsHelper]: sends to Firebase so the taxonomy can be verified in DebugView, and
 * mirrors every call to logcat so the payload is readable without leaving the terminal.
 *
 * Debug events land in the same GA4 property as production. Filter them out with the tags
 * [AnalyticsEnvironment] sets (`traffic_type=internal`, `env=debug`); the DebugView stream itself
 * is opt-in per device: `adb shell setprop debug.firebase.analytics.app untangle.ai.kr`.
 */
internal class DebugAnalyticsHelper @Inject constructor(
    private val firebase: FirebaseAnalyticsHelper,
    private val logcat: StubAnalyticsHelper,
) : AnalyticsHelper {
    override fun logEvent(type: String, params: Map<String, Any?>) {
        logcat.logEvent(type, params)
        firebase.logEvent(type, params)
    }

    override fun setUserId(id: String?) {
        logcat.setUserId(id)
        firebase.setUserId(id)
    }

    override fun setUserProperty(name: String, value: String?) {
        logcat.setUserProperty(name, value)
        firebase.setUserProperty(name, value)
    }
}
