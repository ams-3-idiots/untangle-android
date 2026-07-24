package com.untangle.core.analytics

import com.google.firebase.crashlytics.FirebaseCrashlytics
import javax.inject.Inject

/**
 * Real [CrashReporter] backed by Firebase Crashlytics, bound in the `release` build type.
 * Lives in src/main so it also compiles under debug — safe because `firebase-crashlytics` is
 * an all-variant dependency and this class is only instantiated by the release binding.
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
