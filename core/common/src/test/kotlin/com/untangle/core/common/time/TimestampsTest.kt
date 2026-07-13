package com.untangle.core.common.time

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * [utcNowIsoMillis] 의 출력 형식·불변식 고정.
 *
 * 시스템 시계 의존이라 정확한 값은 단언하지 않고 **형식(24자·정규식·`Z`·밀리초 3자리)** 과
 * **사전순=시간순 불변식**만 검증한다. `TIMESTAMP_FORMAT` 은 private 이므로 공개 함수 출력으로만 확인.
 */
class TimestampsTest {

    /** `yyyy-MM-dd'T'HH:mm:ss.SSS'Z'` = 4+1+2+1+2 + T + 2+1+2+1+2 + . + 3 + Z = 24자 고정. */
    @Test
    fun output_isExactly24Chars() {
        assertThat(utcNowIsoMillis()).hasLength(24)
    }

    /** UTC ISO-8601 밀리초 포맷 정규식 전체 매칭. */
    @Test
    fun output_matchesIsoMillisUtcRegex() {
        val regex = Regex("""^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}\.\d{3}Z$""")
        assertThat(regex.matches(utcNowIsoMillis())).isTrue()
    }

    /** 항상 `Z`(UTC)로 끝난다 — 로컬 오프셋을 붙이지 않는다. */
    @Test
    fun output_alwaysEndsWithZ() {
        assertThat(utcNowIsoMillis()).endsWith("Z")
    }

    /** 밀리초 세그먼트(index 20..22, `.` 다음 3자)는 항상 3자리 숫자로 고정된다. */
    @Test
    fun output_hasThreeDigitMillis() {
        val stamp = utcNowIsoMillis()
        assertThat(stamp[19]).isEqualTo('.')
        val millis = stamp.substring(20, 23)
        assertThat(millis).hasLength(3)
        assertThat(millis.all { it.isDigit() }).isTrue()
    }

    /**
     * 사전순 정렬 = 시간순 정렬 불변식. 짧은 간격으로 두 번 호출해 문자열 비교가 시간 순서와
     * 모순되지 않는지 확인(같은 ms 면 동일 문자열, 아니면 나중 호출이 사전순으로 크거나 같다).
     * 시계가 뒤로 가지 않는다는 전제(핀 포맷의 목적) 하에 `first <= second` 가 성립해야 한다.
     */
    @Test
    fun lexicographicOrderMatchesChronological() {
        val first = utcNowIsoMillis()
        val second = utcNowIsoMillis()
        assertThat(first <= second).isTrue()
    }
}
