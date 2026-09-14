package com.untangle.feature.chat.presentation

import com.google.common.truth.Truth.assertThat
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.network.error.HttpResponseStatus
import com.untangle.feature.chat.domain.model.ChatOutcome
import org.junit.Test

/**
 * wire 값은 리포트에 그대로 남는 계약이다. 단언에 상수가 아니라 **문자열 리터럴**을 쓰는 이유 —
 * 상수를 참조하면 상수를 고친 순간 테스트도 함께 "고쳐져" 변경이 드러나지 않는다.
 */
class ChatAnalyticsTest {

    @Test
    fun `a null status means the request never reached the server`() {
        assertThat(wire(null)).isEqualTo("offline")
    }

    @Test
    fun `failure buckets follow the same split as the user-facing copy`() {
        assertThat(wire(HttpResponseStatus.TooManyRequests)).isEqualTo("rate_limited")
        assertThat(wire(HttpResponseStatus.NotFound)).isEqualTo("session_expired")
        assertThat(wire(HttpResponseStatus.BadRequest)).isEqualTo("invalid_request")
        assertThat(wire(HttpResponseStatus.UnprocessableEntity)).isEqualTo("invalid_request")
        assertThat(wire(HttpResponseStatus.Unauthorized)).isEqualTo("unauthorized")
        assertThat(wire(HttpResponseStatus.Forbidden)).isEqualTo("unauthorized")
    }

    @Test
    fun `a spent quota splits only the 429 bucket`() {
        assertThat(wire(HttpResponseStatus.TooManyRequests, quotaExceeded = true)).isEqualTo("quota_exceeded")
        assertThat(wire(HttpResponseStatus.ServiceUnavailable, quotaExceeded = true)).isEqualTo("server_error")
    }

    @Test
    fun `every 5xx lands in one server bucket`() {
        val serverErrors = HttpResponseStatus.entries.filter { it.code in 500..599 }

        assertThat(serverErrors).isNotEmpty()
        serverErrors.forEach { assertThat(wire(it)).isEqualTo("server_error") }
    }

    @Test
    fun `unmodelled codes stay in one low-cardinality bucket`() {
        assertThat(wire(HttpResponseStatus.Unknown)).isEqualTo("unknown")
        assertThat(wire(HttpResponseStatus.Conflict)).isEqualTo("unknown")
        assertThat(wire(HttpResponseStatus.RequestTimeout)).isEqualTo("unknown")
    }

    @Test
    fun `no status can produce a value outside the declared vocabulary`() {
        val vocabulary = setOf(
            "offline", "rate_limited", "quota_exceeded", "server_error",
            "invalid_request", "session_expired", "unauthorized", "unknown",
        )

        val produced = (HttpResponseStatus.entries + null)
            .flatMap { listOf(wire(it), wire(it, quotaExceeded = true)) }
            .toSet()

        assertThat(vocabulary).containsAtLeastElementsIn(produced)
    }

    private fun wire(status: HttpResponseStatus?, quotaExceeded: Boolean = false) =
        ChatOutcome.Failure(status, quotaExceeded).wireName()

    @Test
    fun `a sent turn carries where it sits in the conversation, never what was said`() {
        val helper = RecordingAnalyticsHelper()

        helper.logChatTurnSent(onboarding = false, turnIndex = 3, textLength = 42)

        val (name, params) = helper.events.single()
        assertThat(name).isEqualTo("chat_turn_sent")
        assertThat(params).containsExactly(
            "onboarding", false,
            "turn_index", 3,
            "text_length", 42,
        )
    }

    @Test
    fun `a saved card names its kind and both sides of the funnel`() {
        val helper = RecordingAnalyticsHelper()

        helper.logChatCardSaved(
            onboarding = true,
            cardType = CardType.Dump,
            offeredCount = 5,
            savedCount = 2,
        )

        val (name, params) = helper.events.single()
        assertThat(name).isEqualTo("chat_card_saved")
        assertThat(params).containsExactly(
            "onboarding", true,
            "card_type", "dump",
            "offered_count", 5,
            "saved_count", 2,
        )
    }

    @Test
    fun `card kinds and task sources stay paired`() {
        assertThat(CardType.Dump.wire).isEqualTo("dump")
        assertThat(CardType.Dump.taskSource).isEqualTo("ai_dump")
        assertThat(CardType.Split.wire).isEqualTo("split")
        assertThat(CardType.Split.taskSource).isEqualTo("ai_split")
    }

    @Test
    fun `a created row describes itself — a missing size is unknown, not zero`() {
        val helper = RecordingAnalyticsHelper()

        helper.logTaskCreated(
            onboarding = false,
            taskId = "s1",
            source = CardType.Split,
            sizeAtCreation = null,
            titleLength = 7,
            parentId = "p1",
        )

        val (name, params) = helper.events.single()
        assertThat(name).isEqualTo("task_created")
        assertThat(params).containsExactly(
            "onboarding", false,
            "task_id", "s1",
            "source", "ai_split",
            "size_at_creation", null,
            "title_length", 7,
            "parent_id", "p1",
        )
    }

    @Test
    fun `a dumped row carries its own estimate and no parent`() {
        val helper = RecordingAnalyticsHelper()

        helper.logTaskCreated(
            onboarding = false,
            taskId = "t1",
            source = CardType.Dump,
            sizeAtCreation = 25,
            titleLength = 3,
            parentId = null,
        )

        val params = helper.events.single().second
        assertThat(params["source"]).isEqualTo("ai_dump")
        assertThat(params["size_at_creation"]).isEqualTo(25)
        assertThat(params["parent_id"]).isNull()
    }

    @Test
    fun `a saved split points at the parent and says whether the AI needed a second try`() {
        val helper = RecordingAnalyticsHelper()

        helper.logTaskSplitSaved(
            onboarding = false,
            taskId = "p1",
            subtaskCount = 4,
            regenerated = true,
        )

        val (name, params) = helper.events.single()
        assertThat(name).isEqualTo("task_split_saved")
        assertThat(params).containsExactly(
            "onboarding", false,
            "task_id", "p1",
            "subtask_count", 4,
            "regenerated", true,
        )
    }
}

private class RecordingAnalyticsHelper : AnalyticsHelper {

    val events = mutableListOf<Pair<String, Map<String, Any?>>>()

    override fun logEvent(type: String, params: Map<String, Any?>) {
        events += type to params
    }

    override fun setUserId(id: String?) = Unit

    override fun setUserProperty(name: String, value: String?) = Unit
}
