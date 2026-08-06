package com.untangle.core.analytics.environment.impl

/**
 * build type을 GA4 wire 값으로 옮기는 규칙. [AnalyticsParams]와 같은 이유로 `android.*`를 쓰지
 * 않는다 — 이 판정이 틀리면 데이터가 조용히 버려지므로 순수 함수로 두고 테스트가 못 박는다.
 *
 * 두 자리에 나눠 싣는다. [TRAFFIC_TYPE]은 **기본 이벤트 파라미터**로 GA4 내부 트래픽 데이터
 * 필터가 읽는 자리이고, [ENV]는 **user property**로 build type 이름을 그대로 들고 있다.
 *
 * 이름을 이벤트 파라미터로도 싣지 않는 이유는 측정기준 등록이 하나 더 늘기 때문이고, user
 * property 쪽을 남기는 이유는 그것이 **필터와 독립인 두 번째 경로**이기 때문이다: 필터는 이벤트마다
 * `traffic_type`이 붙어 있어야 동작하는데 SDK 자동 이벤트(`session_start`·`first_open` — 세션·
 * 사용자 수를 만드는 것들)에 기본 파라미터가 병합되는지는 실측 전까지 가정이다. user property는
 * 측정 서비스가 앱 인스턴스 단위로 들고 있다가 **자동 이벤트를 포함한 모든 이벤트에 조인**하므로
 * 그 가정과 무관하게 세그먼트를 자를 수 있다.
 */
internal object EnvironmentTags {

    /** user property 이름 — GA4 콘솔에 사용자 범위 측정기준으로 등록하는 키. */
    const val ENV = "env"

    private const val TRAFFIC_TYPE = "traffic_type"
    private const val INTERNAL = "internal"
    private const val RELEASE = "release"

    /**
     * release는 **빈 맵**이고, 그것이 곧 계약이다.
     *
     * `traffic_type`은 `internal` 값으로만 의미가 있고 **부재가 곧 "외부"**다. release에
     * `external`을 실으면 프로덕션 전 이벤트에 쓸모없는 파라미터가 하나 늘 뿐이고, 필터를 값이
     * 아니라 존재 여부로 잘못 걸어두면 프로덕션 데이터가 통째로 버려진다(부재는 매칭될 수 없다).
     *
     * 빈 맵은 호출부에서 `setDefaultEventParameters(null)`이 되어 **기존 기본 파라미터를 해제**하는데,
     * 이것도 의도다 — 세 build type이 `applicationId`를 공유하므로 debug 위에 release를 덮어 설치하면
     * 직전 `traffic_type=internal`이 앱 DB에 남아 있고, 해제하지 않으면 그 프로덕션 세션이 내부
     * 트래픽으로 폐기된다.
     */
    fun defaultParams(buildType: String): Map<String, Any?> = if (buildType == RELEASE) {
        emptyMap()
    } else {
        mapOf(TRAFFIC_TYPE to INTERNAL)
    }
}
