package com.untangle.core.analytics.environment.impl

/**
 * 두 자리는 서로를 대신할 수 없다. [TRAFFIC_TYPE]은 GA4 내부 트래픽 필터가 읽는 유일한 자리(기본
 * 이벤트 파라미터)지만 SDK 자동 이벤트(`session_start`·`first_open`)에 병합되는지가 실측 전까지
 * 가정이고, user property인 [ENV]는 그 가정 밖에서 조인된다.
 */
internal object EnvironmentTags {

    /** GA4 콘솔에 사용자 범위 측정기준으로 등록해야 하는 키. */
    const val ENV = "env"

    private const val TRAFFIC_TYPE = "traffic_type"
    private const val INTERNAL = "internal"
    private const val RELEASE = "release"

    /**
     * release가 **빈 맵**인 것이 계약이다. `traffic_type`은 `internal` 값으로만 의미가 있고
     * **부재가 곧 "외부"**라 필터를 존재 여부로 잘못 걸면 프로덕션 데이터가 통째로 버려진다.
     * 빈 맵이 `setDefaultEventParameters(null)`로 기존 값을 **해제**하는 것도 의도다 — 세 build
     * type이 `applicationId`를 공유해 debug 위에 덮어 설치한 release가 직전 값을 여기서 털어낸다.
     */
    fun defaultParams(buildType: String): Map<String, Any?> = if (buildType == RELEASE) {
        emptyMap()
    } else {
        mapOf(TRAFFIC_TYPE to INTERNAL)
    }
}
