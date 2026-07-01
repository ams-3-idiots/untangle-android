package com.untangle.core.analytics

import com.google.firebase.analytics.FirebaseAnalytics
import javax.inject.Inject

/**
 * Real [AnalyticsHelper] backed by Firebase Analytics. Bound in the `release`
 * build type (see src/release AnalyticsModule).
 *
 * Lives in src/main (not src/release) so it also compiles under the debug
 * variant; that is safe because `firebase-analytics` is an all-variant
 * dependency and this class is only instantiated when the release binding
 * requests it.
 */
internal class FirebaseAnalyticsHelper @Inject constructor(
    private val firebaseAnalytics: FirebaseAnalytics,
) : AnalyticsHelper {
    override fun logEvent(type: String) {
        // TODO: forward typed params once logEvent(AnalyticsEvent) lands.
        firebaseAnalytics.logEvent(type, null)
    }
}
