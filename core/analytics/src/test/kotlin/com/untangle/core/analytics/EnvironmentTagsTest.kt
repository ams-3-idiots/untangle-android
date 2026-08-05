package com.untangle.core.analytics

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * 태그 값을 리터럴로 못 박는다 — 상수 이름이 아니라 **wire 문자열**이 계약이고, GA4 필터와 보고서는
 * 그 문자열만 본다.
 */
class EnvironmentTagsTest {

    @Test
    fun `debug is tagged and marked as internal traffic`() {
        val params = EnvironmentTags.defaultParams("debug")

        assertThat(params).containsExactly("env", "debug", "traffic_type", "internal")
    }

    @Test
    fun `benchmark is tagged and marked as internal traffic`() {
        val params = EnvironmentTags.defaultParams("benchmark")

        assertThat(params).containsExactly("env", "benchmark", "traffic_type", "internal")
    }

    /**
     * `traffic_type`은 `internal` 값으로만 의미가 있고 **부재가 곧 "외부"**다. release에도 실어
     * 두면, 내부 트래픽 필터를 값이 아니라 존재 여부로 걸었을 때 프로덕션 데이터가 통째로
     * 버려진다(부재는 매칭될 수 없다). `env`는 release에도 보내야 `(not set)`이 되지 않는다.
     */
    @Test
    fun `release carries env but never traffic_type — presence-matching filters would discard production`() {
        val params = EnvironmentTags.defaultParams("release")

        assertThat(params).containsExactly("env", "release")
        assertThat(params).doesNotContainKey("traffic_type")
    }
}
