package com.untangle.core.analytics.environment.impl

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * 태그 값을 리터럴로 못 박는다 — 상수 이름이 아니라 **wire 문자열**이 계약이고, GA4 필터는 그
 * 문자열만 본다.
 */
class EnvironmentTagsTest {

    @Test
    fun `debug는 내부 트래픽으로 표시된다`() {
        assertThat(EnvironmentTags.defaultParams("debug"))
            .containsExactly("traffic_type", "internal")
    }

    /** benchmark는 release에서 파생되지만 **내부**다 — 놓치면 벤치마크 실행이 프로덕션에 섞인다. */
    @Test
    fun `benchmark도 내부 트래픽이다`() {
        assertThat(EnvironmentTags.defaultParams("benchmark"))
            .containsExactly("traffic_type", "internal")
    }

    /**
     * `traffic_type`은 `internal` 값으로만 의미가 있고 **부재가 곧 "외부"**다. release에도 실어
     * 두면, 내부 트래픽 필터를 값이 아니라 존재 여부로 걸었을 때 프로덕션 데이터가 통째로
     * 버려진다(부재는 매칭될 수 없다).
     */
    @Test
    fun `release는 아무 태그도 싣지 않는다 — 존재 여부로 거는 필터가 프로덕션을 버리지 않도록`() {
        assertThat(EnvironmentTags.defaultParams("release")).isEmpty()
    }

    /**
     * 빈 맵은 호출부에서 `setDefaultEventParameters(null)`이 되어 기존 기본 파라미터를 **해제**한다.
     * 세 build type이 `applicationId`를 공유하므로 debug 위에 덮어 설치한 release가 직전
     * `traffic_type=internal`을 지우는 경로가 바로 이것이다 — 비는 것이 release 하나여야 성립한다.
     */
    @Test
    fun `비는 것은 release뿐 — 해제는 그 하나의 의미여야 한다`() {
        assertThat(EnvironmentTags.defaultParams("debug")).isNotEmpty()
        assertThat(EnvironmentTags.defaultParams("benchmark")).isNotEmpty()
        assertThat(EnvironmentTags.defaultParams("")).isNotEmpty()
    }
}
