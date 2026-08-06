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

/**
 * [AnalyticsEnvironment]의 Firebase 구현. **기본 이벤트 파라미터와 user property 두 자리**에
 * 세우는데, 둘은 같은 사실의 사본이 아니라 **서로를 대신할 수 없는 다른 경로**다.
 *
 * `setDefaultEventParameters`는 SDK 자동 이벤트(`first_open`·`session_start`·`user_engagement` —
 * Users/Sessions 지표를 실제로 만드는 것들)에 올라탈 수 있는 유일한 클라이언트 훅이고, GA4 내부
 * 트래픽 필터가 읽는 것도 그 이벤트 파라미터뿐이다. SDK는 이 값을 호출마다 들고 있지 않고 측정
 * 서비스 쪽 테이블(`default_event_params`, 키가 `app_id` 하나)에 영속한다.
 *
 * ⚠️ 다만 그 병합이 자동 이벤트까지 닿는지는 **DebugView 실측으로만 확인된다**. 닿지 않으면 내부
 * 기기의 이벤트는 걸러지는데 **세션·사용자 수는 남아** 리포트에 이벤트 없는 세션이 생긴다. user
 * property가 그 경우의 경로다 — 측정 서비스가 앱 인스턴스 단위로 들고 있다가 자동 이벤트를 포함한
 * 모든 이벤트에 조인하므로, 필터가 못 잡는 것을 세그먼트로 자를 수 있다
 * (`docs/analytics/ga4-dimensions.md`).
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

        // build type 이름은 여기에만 실린다 — 이벤트 파라미터로 중복해 실으면 측정기준 등록이
        // 하나 더 늘고, 필터가 읽는 것은 어차피 traffic_type이다.
        val property = AnalyticsParams.normalizeUserProperty(EnvironmentTags.ENV, buildType)
        firebaseAnalytics.setUserProperty(property.name, property.value)

        // 이 경로는 `AnalyticsHelper`를 거치지 않아 `StubAnalyticsHelper`의 미러가 닿지 않는다 —
        // 정규화가 이름을 drop하거나 값을 자르면 여기서 찍지 않는 한 어디에도 남지 않는다.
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
