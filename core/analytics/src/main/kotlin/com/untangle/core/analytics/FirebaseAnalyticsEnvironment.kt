package com.untangle.core.analytics

import android.util.Log
import com.google.firebase.analytics.FirebaseAnalytics
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [AnalyticsEnvironment]의 Firebase 구현. 태그는 **기본 이벤트 파라미터** 한 자리에만 세운다.
 *
 * `setDefaultEventParameters`는 SDK 자동 이벤트(`first_open`·`session_start`·`user_engagement` —
 * Users/Sessions 지표를 실제로 오염시키는 것들)에 올라탈 수 있는 유일한 클라이언트 훅이다. SDK는 이
 * 값을 호출마다 들고 있지 않고 측정 서비스 쪽 테이블(`default_event_params`, 키가 `app_id` 하나)에
 * 영속하므로 특정 `logEvent`에 매이지 않는다.
 *
 * ⚠️ 그 병합이 자동 이벤트까지 실제로 닿는지는 **DebugView 실측으로만 확인된다**. 닿지 않으면
 * 내부 세션이 사용자·세션 수에 그대로 남으므로, 필터를 사용 중(Active)으로 올리기 전에
 * `session_start`를 직접 열어 봐야 한다(`docs/analytics/ga4-dimensions.md`).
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
        // release의 빈 맵은 `null`이 되어 기존 기본 파라미터를 해제한다 — 이전 설치가 남긴
        // `traffic_type=internal`을 지우는 자리다([EnvironmentTags.defaultParams]).
        firebaseAnalytics.setDefaultEventParameters(defaults.params.toBundle())

        // 이 경로는 `AnalyticsHelper`를 거치지 않아 `StubAnalyticsHelper`의 미러가 닿지 않는다 —
        // 정규화가 이름을 drop하거나 값을 자르면 여기서 찍지 않는 한 어디에도 남지 않는다.
        if (BuildConfig.DEBUG) {
            defaults.warnings.forEach { Log.w(TAG, it) }
            Log.d(TAG, "environment $buildType ${defaults.params.render()}")
        }
    }

    private companion object {
        /** [StubAnalyticsHelper]와 같은 태그 — 계측 관련 줄은 한 필터로 읽힌다. */
        const val TAG = "Analytics"
    }
}
