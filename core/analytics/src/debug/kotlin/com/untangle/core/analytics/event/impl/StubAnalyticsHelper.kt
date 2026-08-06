package com.untangle.core.analytics.event.impl

import android.util.Log
import com.untangle.core.analytics.event.api.AnalyticsHelper
import javax.inject.Inject

/**
 * Logcat-only [AnalyticsHelper]. Prints the **normalized** payload, so the line shows what the
 * Bundle would carry rather than what the call site passed; it is also the only place
 * [AnalyticsParams] warnings (dropped or truncated values) surface.
 *
 * Not bound on its own — [DebugAnalyticsHelper] composes it with the Firebase sink.
 */
internal class StubAnalyticsHelper @Inject constructor() : AnalyticsHelper {
    override fun logEvent(type: String, params: Map<String, Any?>) {
        val normalized = AnalyticsParams.normalize(type, params)
        Log.d(TAG, "event $type ${normalized.params.render()}")
        normalized.warnings.forEach { Log.w(TAG, it) }
    }

    override fun setUserId(id: String?) {
        // 앞 8자만 — 설정/해제 확인과 서로 다른 계정 구분에는 충분하고, 서버 내부 식별자
        // 전체가 화면 공유·버그 리포트에 실려 나가지 않는다.
        Log.d(TAG, "userId = ${id?.let { "${it.take(ID_LOG_PREFIX)}…" }}")
    }

    override fun setUserProperty(name: String, value: String?) {
        val normalized = AnalyticsParams.normalizeUserProperty(name, value)
        Log.d(TAG, "userProperty $name = ${normalized.value}")
        normalized.warnings.forEach { Log.w(TAG, it) }
    }

    private companion object {
        const val TAG = "Analytics"
        const val ID_LOG_PREFIX = 8
    }
}
