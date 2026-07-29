package com.untangle.feature.login.data.repository

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.util.Base64

/**
 * [analyticsUserId]의 실패 모드를 고정한다. 계측 신원의 **유일한 출처**이자 서버 계약이 아니라
 * 토큰 내부 구조에 의존하는 지점이라, 조용히 null이 되는(=전부 익명) 회귀를 여기서 잡는다.
 *
 * 픽스처는 전부 이 파일에서 합성한다 — 실제 토큰 값은 어디에도 남기지 않는다.
 */
class AnalyticsUserIdTest {

    @Test
    fun `sub claim을 UUID로 읽는다`() {
        assertThat(analyticsUserId(jwt("""{"sub":"$SUBJECT","iat":1700000000}""")))
            .isEqualTo(SUBJECT)
    }

    @Test
    fun `base64url 알파벳을 디코드한다`() {
        // 표준 base64 디코더는 `-`/`_`에서 깨진다 — 이 픽스처가 그 문자를 실제로 포함하는지
        // 먼저 확인해, 인코딩이 바뀌어 검증이 무의미해지는 것을 막는다.
        val token = jwt("""{"sub":"$SUBJECT","scope":"a?","iat":1700000000}""")
        val payload = token.split('.')[1]
        assertThat(payload.any { it == '-' || it == '_' }).isTrue()

        assertThat(analyticsUserId(token)).isEqualTo(SUBJECT)
    }

    @Test
    fun `패딩이 없어도 디코드한다`() {
        // JWT 페이로드는 패딩(`=`)을 떼고 실린다.
        val token = jwt("""{"sub":"$SUBJECT"}""")
        assertThat(token).doesNotContain("=")

        assertThat(analyticsUserId(token)).isEqualTo(SUBJECT)
    }

    @Test
    fun `대문자 UUID도 받는다`() {
        val upper = SUBJECT.uppercase()
        assertThat(analyticsUserId(jwt("""{"sub":"$upper"}"""))).isEqualTo(upper)
    }

    @Test
    fun `sub claim이 없으면 null`() {
        assertThat(analyticsUserId(jwt("""{"iat":1700000000,"exp":1700003600}"""))).isNull()
    }

    @Test
    fun `sub가 UUID 형태가 아니면 null`() {
        // 이메일이 오면 GA4 PII 정책 위반이라 절대 통과시키지 않는다.
        assertThat(analyticsUserId(jwt("""{"sub":"user@example.com"}"""))).isNull()
        assertThat(analyticsUserId(jwt("""{"sub":"12345"}"""))).isNull()
        assertThat(analyticsUserId(jwt("""{"sub":""}"""))).isNull()
        assertThat(analyticsUserId(jwt("""{"sub":"${SUBJECT.dropLast(1)}"}"""))).isNull()
    }

    @Test
    fun `sub가 문자열이 아니면 null`() {
        assertThat(analyticsUserId(jwt("""{"sub":12345}"""))).isNull()
        assertThat(analyticsUserId(jwt("""{"sub":{"id":"$SUBJECT"}}"""))).isNull()
        assertThat(analyticsUserId(jwt("""{"sub":null}"""))).isNull()
    }

    @Test
    fun `세그먼트 수가 3이 아니면 null`() {
        val payload = encode("""{"sub":"$SUBJECT"}""")
        assertThat(analyticsUserId(payload)).isNull()
        assertThat(analyticsUserId("header.$payload")).isNull()
        assertThat(analyticsUserId("header.$payload.signature.extra")).isNull()
    }

    @Test
    fun `페이로드가 깨져도 throw하지 않고 null`() {
        assertThat(analyticsUserId("header.!!!not-base64!!!.signature")).isNull()
        assertThat(analyticsUserId("header.${encode("not json")}.signature")).isNull()
        assertThat(analyticsUserId("header.${encode("[1,2,3]")}.signature")).isNull()
        assertThat(analyticsUserId("header..signature")).isNull()
    }

    @Test
    fun `토큰이 없거나 비어 있으면 null`() {
        assertThat(analyticsUserId(null)).isNull()
        assertThat(analyticsUserId("")).isNull()
        assertThat(analyticsUserId("...")).isNull()
    }

    private fun jwt(payloadJson: String): String = "header.${encode(payloadJson)}.signature"

    private fun encode(raw: String): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(raw.toByteArray())

    private companion object {
        /** 합성 UUID — 실제 사용자 id가 아니다. */
        const val SUBJECT = "3f2504e0-4f89-41d3-9a0c-0305e82c3301"
    }
}
