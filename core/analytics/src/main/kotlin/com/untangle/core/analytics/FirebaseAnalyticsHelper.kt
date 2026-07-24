package com.untangle.core.analytics

import com.google.firebase.analytics.FirebaseAnalytics
import javax.inject.Inject

/**
 * Real [AnalyticsHelper] backed by Firebase Analytics, bound in the `release` build type.
 * Lives in src/main so it also compiles under debug — safe because `firebase-analytics` is
 * an all-variant dependency and this class is only instantiated by the release binding.
 */
internal class FirebaseAnalyticsHelper @Inject constructor(
    private val firebaseAnalytics: FirebaseAnalytics,
) : AnalyticsHelper {
    override fun logEvent(type: String) {
        // TODO(analytics-typed-events): logEvent(AnalyticsEvent) 확장 도입 시 typed params를
        // Bundle로 전달 — 현재는 String type뿐이라 두 번째 인자 null.
        firebaseAnalytics.logEvent(type, null)
    }
}
