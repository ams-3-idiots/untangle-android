package com.untangle.core.analytics

/**
 * build type을 GA4 wire 값으로 옮기는 규칙. [AnalyticsParams]와 같은 이유로 `android.*`를 쓰지
 * 않는다 — 이 판정이 틀리면 데이터가 조용히 버려지므로 순수 함수로 두고 테스트가 못 박는다.
 *
 * 싣는 것은 [TRAFFIC_TYPE] 하나다. GA4 내부 트래픽 데이터 필터가 읽는 자리이자 맞춤 측정기준
 * 등록이 필요 없는 유일한 값이라, 이 하나로 internal/external이 갈린다. **build type별 이름을
 * 따로 싣지 않으므로 debug와 benchmark는 구분되지 않는다** — 둘 다 "내부"라는 사실만 남는다.
 */
internal object EnvironmentTags {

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
