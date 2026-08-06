package com.untangle.core.analytics.crash.impl

import android.util.Log
import com.untangle.core.analytics.crash.api.CrashReporter
import javax.inject.Inject

/**
 * Debug-build [CrashReporter]: echoes reports to logcat only, keeping the production
 * Crashlytics dashboard clean.
 *
 * 예외 메시지를 레닥션하지 않는다 — logcat은 기기를 떠나지 않으므로 디버깅 충실도를 낮출 이유가
 * 없다(release [FirebaseCrashReporter] 는 전량 폐기).
 */
internal class StubCrashReporter @Inject constructor() : CrashReporter {
    override fun recordException(throwable: Throwable) {
        Log.d(TAG, "recordException: $throwable")
    }

    override fun log(message: String) {
        Log.d(TAG, "log: $message")
    }

    private companion object {
        const val TAG = "CrashReporter"
    }
}
