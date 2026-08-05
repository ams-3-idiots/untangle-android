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
 * Users/Sessions 지표를 실제로 오염시키는 것들)에 올라탈 수 있는 유일한 클라이언트 훅이다. SDK는 이
 * 값을 호출마다 들고 있지 않고 측정 서비스 쪽 테이블(`default_event_params`, 키가 `app_id` 하나)에
 * 영속하므로 특정 `logEvent`에 매이지 않는다.
 *
 * user property는 그 위의 보험이다 — 측정 서비스가 서버 측에서 이후 모든 이벤트에 조인하므로, 기본
 * 파라미터 병합이 어느 이벤트에서 어긋나더라도 환경 구분이 남는다. 둘 다 세우는 값이 하나뿐이라
 * 비용은 시작 시 쓰기 두 번이다.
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

        // 이 경로는 `AnalyticsHelper`를 거치지 않아 `StubAnalyticsHelper`의 미러가 닿지 않는다 —
        // 정규화가 이름을 drop하거나 값을 자르면 여기서 찍지 않는 한 어디에도 남지 않는다.
        if (BuildConfig.DEBUG) {
            (defaults.warnings + property.warnings).forEach { Log.w(TAG, it) }
            Log.d(TAG, "environment ${defaults.params.render()}")
        }
    }

    private companion object {
        /** [StubAnalyticsHelper]와 같은 태그 — 계측 관련 줄은 한 필터로 읽힌다. */
        const val TAG = "Analytics"
    }
}
