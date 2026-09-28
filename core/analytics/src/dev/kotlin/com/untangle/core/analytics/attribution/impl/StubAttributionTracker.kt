package com.untangle.core.analytics.attribution.impl

import android.util.Log
import com.untangle.core.analytics.attribution.api.AttributionTracker
import javax.inject.Inject

internal class StubAttributionTracker @Inject constructor() : AttributionTracker {
    override fun start() {
        Log.d(TAG, "start")
    }

    override fun setUserId(id: String?) {
        // 앞 8자만 — AnalyticsHelper.setUserId와 같은 값이라 같은 레닥션을 적용한다(StubAnalyticsHelper).
        Log.d(TAG, "userId = ${id?.let { "${it.take(ID_LOG_PREFIX)}…" }}")
    }

    override fun trackSignUp(method: String) {
        Log.d(TAG, "trackSignUp method=$method")
    }

    override fun trackTutorialCompleted() {
        Log.d(TAG, "trackTutorialCompleted")
    }

    private companion object {
        const val TAG = "Attribution"
        const val ID_LOG_PREFIX = 8
    }
}
