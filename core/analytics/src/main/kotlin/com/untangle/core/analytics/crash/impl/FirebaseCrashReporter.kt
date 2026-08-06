package com.untangle.core.analytics.crash.impl

import com.google.firebase.crashlytics.FirebaseCrashlytics
import com.untangle.core.analytics.crash.api.CrashReporter
import javax.inject.Inject

/**
 * Real [CrashReporter] backed by Firebase Crashlytics, bound in the `release` build type.
 * Lives in src/main so it also compiles under debug — safe because `firebase-crashlytics` is
 * an all-variant dependency and this class is only instantiated by the release binding.
 *
 * 기기를 떠나는 유일한 지점이라 예외 메시지는 여기서 전량 폐기한다([redactedForReport]) — 호출부마다
 * 거르면 새 호출부가 생길 때마다 뚫린다. debug [StubCrashReporter] 는 원문을 그대로 둔다.
 */
internal class FirebaseCrashReporter @Inject constructor(
    private val crashlytics: FirebaseCrashlytics,
) : CrashReporter {
    override fun recordException(throwable: Throwable) {
        crashlytics.recordException(throwable.redactedForReport())
    }

    override fun log(message: String) {
        crashlytics.log(message)
    }
}
