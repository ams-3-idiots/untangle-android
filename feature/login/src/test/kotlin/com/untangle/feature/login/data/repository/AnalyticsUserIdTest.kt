package com.untangle.feature.login.data.repository

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * [analyticsUserId]의 수용/거부 경계와 [carriedUserId]의 승계 규칙을 고정한다. 계측 신원의
 * **유일한 출처**라 조용히 null이 되면(=전부 익명) 어디서도 드러나지 않고, 값이 오염되면 서로
 * 다른 사람이 한 사람으로 합쳐진다.
 *
 * 픽스처는 합성 UUID다 — 실제 식별자는 어디에도 남기지 않는다.
 */
class AnalyticsUserIdTest {

    // ---- 저장된 서버 userId를 읽는다 ----

    @Test
    fun `저장된 서버 userId를 그대로 쓴다`() {
        assertThat(analyticsUserId(SERVER_ID)).isEqualTo(SERVER_ID)
    }

    @Test
    fun `대문자 UUID도 받는다`() {
        val upper = SERVER_ID.uppercase()
        assertThat(analyticsUserId(upper)).isEqualTo(upper)
    }

    @Test
    fun `저장된 값이 없으면 null`() {
        // dev test-login 세션과 저장 이전에 만들어진 세션이 이 경로다 — 익명이 정상 동작이다.
        assertThat(analyticsUserId(null)).isNull()
    }

    // ---- fail-closed: 형태가 어긋나면 익명 ----

    @Test
    fun `PII 형태의 값은 거부한다`() {
        // 이메일이 GA4로 나가면 정책 위반. 폴백이 없으므로 거부는 곧 익명이다.
        assertThat(analyticsUserId("user@example.com")).isNull()
        assertThat(analyticsUserId("김영희")).isNull()
        assertThat(analyticsUserId("id with space")).isNull()
    }

    @Test
    fun `UUID가 아닌 값은 거부한다`() {
        assertThat(analyticsUserId("42")).isNull()
        assertThat(analyticsUserId("usr_9fA-3")).isNull()
        assertThat(analyticsUserId(SERVER_ID.dropLast(1))).isNull()
        assertThat(analyticsUserId(SERVER_ID.replace('-', '_'))).isNull()
    }

    @Test
    fun `빈 값은 거부한다`() {
        assertThat(analyticsUserId("")).isNull()
        assertThat(analyticsUserId("   ")).isNull()
        assertThat(analyticsUserId("\n")).isNull()
    }

    // ---- 승계: 응답에 userId가 없는 refresh·test-login ----

    @Test
    fun `로그인 응답의 userId가 저장된 값을 대체한다`() {
        assertThat(carriedUserId(SERVER_ID, OTHER_ID)).isEqualTo(SERVER_ID)
    }

    @Test
    fun `응답에 userId가 없으면 저장된 값을 승계한다`() {
        // rotation 경로. 여기서 null을 그대로 쓰면 세션 도중 익명이 되고 되돌릴 방법이 없다.
        assertThat(carriedUserId(null, SERVER_ID)).isEqualTo(SERVER_ID)
    }

    @Test
    fun `양쪽 다 없으면 승계할 것이 없다`() {
        assertThat(carriedUserId(null, null)).isNull()
    }

    private companion object {
        /** 합성 UUID — 실제 사용자 id가 아니다. */
        const val SERVER_ID = "9b1deb4d-3b7d-4bad-9bdd-2b0d7b3dcb6d"
        const val OTHER_ID = "3f2504e0-4f89-41d3-9a0c-0305e82c3301"
    }
}
