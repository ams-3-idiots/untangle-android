package com.untangle.core.analytics.event.impl

import com.untangle.core.analytics.event.api.AnalyticsHelper
import javax.inject.Inject

/**
 * DebugView 스트림은 기기별 opt-in이다:
 * `adb shell setprop debug.firebase.analytics.app untangle.ai.kr.dev`.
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
