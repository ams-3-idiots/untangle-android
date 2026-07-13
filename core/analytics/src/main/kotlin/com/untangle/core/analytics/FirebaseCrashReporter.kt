package com.untangle.core.analytics

import com.google.firebase.crashlytics.FirebaseCrashlytics
import javax.inject.Inject

/**
 * Real [CrashReporter] backed by Firebase Crashlytics. Bound in the `release`
 * build type (see src/release CrashReporterModule).
 *
 * Lives in src/main (not src/release) so it also compiles under the debug
 * variant; that is safe because `firebase-crashlytics` is an all-variant
 * dependency and this class is only instantiated when the release binding
 * requests it.
 */
internal class FirebaseCrashReporter @Inject constructor(
    private val crashlytics: FirebaseCrashlytics,
) : CrashReporter {
    override fun recordException(throwable: Throwable) {
        crashlytics.recordException(throwable)
    }

    override fun log(message: String) {
        crashlytics.log(message)
    }
}
