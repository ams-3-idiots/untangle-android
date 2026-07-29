package com.untangle.feature.chat.presentation

import com.google.common.truth.Truth.assertThat
import com.untangle.core.network.error.HttpResponseStatus
import org.junit.Test

/**
 * Tier 1 — `presentation/ChatAnalytics.kt`의 도메인 → wire 변환. 이 값들은 리포트에 그대로 남는 계약이라
 * 심볼 리네임이나 새 분기가 조용히 바꿔선 안 된다. 테스트가 문자열 리터럴로 단언하는 이유도 같다 —
 * 상수를 참조하면 상수를 고친 순간 테스트도 함께 "고쳐져" 변경이 드러나지 않는다.
 */
class ChatAnalyticsTest {

    @Test
    fun `a null status means the request never reached the server`() {
        assertThat((null as HttpResponseStatus?).wireName()).isEqualTo("offline")
    }

    @Test
    fun `failure buckets follow the same split as the user-facing copy`() {
        assertThat(HttpResponseStatus.TooManyRequests.wireName()).isEqualTo("rate_limited")
        assertThat(HttpResponseStatus.NotFound.wireName()).isEqualTo("session_expired")
        assertThat(HttpResponseStatus.BadRequest.wireName()).isEqualTo("invalid_request")
        assertThat(HttpResponseStatus.UnprocessableEntity.wireName()).isEqualTo("invalid_request")
        assertThat(HttpResponseStatus.Unauthorized.wireName()).isEqualTo("unauthorized")
        assertThat(HttpResponseStatus.Forbidden.wireName()).isEqualTo("unauthorized")
    }

    @Test
    fun `every 5xx lands in one server bucket`() {
        val serverErrors = HttpResponseStatus.entries.filter { it.code in 500..599 }

        assertThat(serverErrors).isNotEmpty()
        serverErrors.forEach { assertThat(it.wireName()).isEqualTo("server_error") }
    }

    @Test
    fun `unmodelled codes stay in one low-cardinality bucket`() {
        // Unknown의 code는 -1이라 어떤 범위 분기에도 걸리지 않는다 — 폴백이 그 자리를 받는다.
        assertThat(HttpResponseStatus.Unknown.wireName()).isEqualTo("unknown")
        assertThat(HttpResponseStatus.Conflict.wireName()).isEqualTo("unknown")
        assertThat(HttpResponseStatus.RequestTimeout.wireName()).isEqualTo("unknown")
    }

    @Test
    fun `no status can produce a value outside the declared vocabulary`() {
        val vocabulary = setOf(
            "offline", "rate_limited", "server_error",
            "invalid_request", "session_expired", "unauthorized", "unknown",
        )

        val produced = (HttpResponseStatus.entries.map { it.wireName() } + null.wireName()).toSet()

        assertThat(vocabulary).containsAtLeastElementsIn(produced)
    }

    @Test
    fun `mode names are snake_case wire values, not symbol names`() {
        assertThat(ChatMode.BrainDump.wireName()).isEqualTo("brain_dump")
        assertThat(ChatMode.Split.wireName()).isEqualTo("split")
        assertThat(ChatMode.QuickAdd.wireName()).isEqualTo("quick_add")
        assertThat(ChatMode.WhatNow.wireName()).isEqualTo("what_now")
        assertThat(ChatMode.None.wireName()).isEqualTo("none")
    }

    @Test
    fun `each mode commits under its own source`() {
        // 쪼개기만 ai_split이다 — 이 구분이 흐려지면 하위 항목과 최상위 할 일이 한 덩어리로 집계된다.
        assertThat(ChatMode.Split.committedTaskSource().wire).isEqualTo("ai_split")
        assertThat(ChatMode.BrainDump.committedTaskSource().wire).isEqualTo("ai_dump")
        assertThat(ChatMode.QuickAdd.committedTaskSource().wire).isEqualTo("ai_quick_add")
        assertThat(ChatMode.WhatNow.committedTaskSource().wire).isEqualTo("ai_suggest")
    }

    @Test
    fun `trigger vocabularies are stable strings`() {
        assertThat(SplitTrigger.entries.map { it.wire })
            .containsExactly("candidate", "edit_sheet", "write_first")
        assertThat(CandidateTrigger.entries.map { it.wire })
            .containsExactly("entry_policy", "after_save")
        assertThat(TaskSource.entries.map { it.wire })
            .containsExactly("ai_dump", "ai_split", "ai_quick_add", "ai_suggest", "split_target")
    }
}
