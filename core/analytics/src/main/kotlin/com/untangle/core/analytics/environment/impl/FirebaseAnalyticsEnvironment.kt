package com.untangle.core.analytics.environment.impl

import android.util.Log
import com.google.firebase.analytics.FirebaseAnalytics
import com.untangle.core.analytics.BuildConfig
import com.untangle.core.analytics.environment.api.AnalyticsEnvironment
import com.untangle.core.analytics.event.impl.AnalyticsParams
import com.untangle.core.analytics.event.impl.render
import com.untangle.core.analytics.event.impl.toBundle
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class FirebaseAnalyticsEnvironment @Inject constructor(
    private val firebaseAnalytics: FirebaseAnalytics,
) : AnalyticsEnvironment {

    /** 호출부는 `Application.onCreate`(메인 스레드) 하나라 플래그로 충분하다. */
    private var started = false

    override fun start(buildType: String) {
        if (started) return
        started = true

        val defaults = AnalyticsParams.normalizeDefaults(EnvironmentTags.defaultParams(buildType))
        firebaseAnalytics.setDefaultEventParameters(defaults.params.toBundle())

        val property = AnalyticsParams.normalizeUserProperty(EnvironmentTags.ENV, buildType)
        firebaseAnalytics.setUserProperty(property.name, property.value)

        // `AnalyticsHelper`를 거치지 않아 `StubAnalyticsHelper`의 미러가 닿지 않는다 — 정규화가
        // 이름을 drop하거나 값을 자르면 여기서 찍지 않는 한 어디에도 남지 않는다.
        if (BuildConfig.DEBUG) {
            (defaults.warnings + property.warnings).forEach { Log.w(TAG, it) }
            Log.d(TAG, "environment $buildType ${defaults.params.render()}")
        }
    }

    private companion object {
        /** `StubAnalyticsHelper`(src/debug)와 같은 태그 — 계측 관련 줄은 한 필터로 읽힌다. */
        const val TAG = "Analytics"
    }
}
