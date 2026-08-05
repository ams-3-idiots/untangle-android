package com.untangle.core.analytics

/**
 * build type을 GA4 wire 값으로 옮기는 규칙. [AnalyticsParams]와 같은 이유로 `android.*`를 쓰지
 * 않는다 — 이 판정이 틀리면 데이터가 조용히 버려지므로 순수 함수로 두고 테스트가 못 박는다.
 */
internal object EnvironmentTags {
    /** 이벤트 파라미터 이름이자 user property 이름 — GA4에선 별도 측정기준이지만 같은 값을 가리킨다. */
    const val ENV = "env"

    private const val TRAFFIC_TYPE = "traffic_type"
    private const val INTERNAL = "internal"
    private const val RELEASE = "release"

    /**
     * [ENV]는 언제나 싣는다 — 프로덕션도 값을 가져야 보고서에서 `(not set)`으로 보이지 않는다.
     *
     * 반면 [TRAFFIC_TYPE]은 **release가 아닐 때만** 싣는다. 이 파라미터는 GA4 내부 트래픽 데이터
     * 필터가 매칭하는 자리이고 `internal` 값으로만 의미가 있다 — **부재가 곧 "외부"**다. release에
     * `external`을 실으면 모든 프로덕션 이벤트에 쓸모없는 파라미터가 하나 늘 뿐이고, 필터를 값이
     * 아니라 존재 여부로 잘못 걸어두면 프로덕션 데이터가 통째로 버려진다(부재는 매칭될 수 없다).
     */
    fun defaultParams(buildType: String): Map<String, Any?> = if (buildType == RELEASE) {
        mapOf(ENV to buildType)
    } else {
        mapOf(ENV to buildType, TRAFFIC_TYPE to INTERNAL)
    }
}
