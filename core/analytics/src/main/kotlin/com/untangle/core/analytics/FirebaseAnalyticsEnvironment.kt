package com.untangle.core.analytics

import android.util.Log
import com.google.firebase.analytics.FirebaseAnalytics
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [AnalyticsEnvironment]의 Firebase 구현. 태그를 **기본 이벤트 파라미터와 user property 양쪽에**
 * 세운다.
 *
 * `setDefaultEventParameters`는 SDK 자동 이벤트(`first_open`·`session_start`·`user_engagement` —
 * Users/Sessions 지표를 실제로 오염시키는 것들)에 올라탈 수 있는 유일한 클라이언트 훅이다. 다만 SDK가
 * 그 자동 이벤트에 defaults를 병합하는지는 우리 소스로 검증할 수 없어서, user property가 그 보험이
 * 된다 — 측정 서비스가 서버 측에서 이후 모든 이벤트에 조인한다.
 */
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

        if (BuildConfig.DEBUG) Log.d(TAG, "environment ${defaults.params.render()}")
    }

    private companion object {
        /** [StubAnalyticsHelper]와 같은 태그 — 계측 관련 줄은 한 필터로 읽힌다. */
        const val TAG = "Analytics"
    }
}
