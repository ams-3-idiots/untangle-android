package com.untangle.feature.onboarding.presentation

import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.network.error.HttpResponseStatus
import com.untangle.core.network.error.httpCodeOrNull
import com.untangle.feature.onboarding.domain.model.ChatOutcome

/*
 * 이벤트 이름·파라미터 키·wire 값은 feature:chat·iOS와 글자 단위로 같아야 BigQuery에서 합쳐진다.
 * 도메인 값은 `.name`이 아니라 `when`/`wire`로 변환하고, 사용자가 쓴 문자열은 길이·개수로만 싣는다.
 */

internal const val TTI_TURN = "chat:turn"

internal enum class CardType(val wire: String, val taskSource: String) {
    Dump("dump", "ai_dump"),
    Split("split", "ai_split"),
}

/** [OnboardingViewModel]의 사용자 문구 분기와 같은 분기여야 화면과 로그가 같은 이야기를 한다. */
internal fun ChatOutcome.Failure.wireName(): String = when (status) {
    null -> "offline"
    HttpResponseStatus.TooManyRequests -> if (quotaExceeded) "quota_exceeded" else "rate_limited"
    HttpResponseStatus.InternalServerError,
    HttpResponseStatus.NotImplemented,
    HttpResponseStatus.BadGateway,
    HttpResponseStatus.ServiceUnavailable,
    HttpResponseStatus.GatewayTimeout,
    -> "server_error"
    HttpResponseStatus.BadRequest, HttpResponseStatus.UnprocessableEntity -> "invalid_request"
    HttpResponseStatus.NotFound -> "session_expired"
    HttpResponseStatus.Unauthorized, HttpResponseStatus.Forbidden -> "unauthorized"
    else -> "unknown"
}

internal fun AnalyticsHelper.logOnboardingChatEntered() = logEvent(EVENT_ONBOARDING_CHAT_ENTERED)

internal fun AnalyticsHelper.logOnboardingCompleted(savedCount: Int, elapsedMs: Long) = logEvent(
    type = EVENT_ONBOARDING_COMPLETED,
    params = mapOf(
        PARAM_SAVED_COUNT to savedCount,
        PARAM_ELAPSED_MS to elapsedMs,
    ),
)

internal fun AnalyticsHelper.logChatAiFailed(failure: ChatOutcome.Failure) = logEvent(
    type = EVENT_CHAT_AI_FAILED,
    params = mapOf(
        PARAM_ONBOARDING to true,
        PARAM_STATUS to failure.wireName(),
        PARAM_HTTP_CODE to failure.status.httpCodeOrNull(),
    ),
)

internal fun AnalyticsHelper.logChatAiThumbsUp() = logEvent(EVENT_CHAT_AI_THUMBS_UP)

/** 응답이 아니라 전송에서 센다 — 실패한 턴도 분모에 남아야 `chat_ai_failed`와 짝지어 성공률이 나온다. */
internal fun AnalyticsHelper.logChatTurnSent(turnIndex: Int, textLength: Int) = logEvent(
    type = EVENT_CHAT_TURN_SENT,
    params = mapOf(
        PARAM_ONBOARDING to true,
        PARAM_TURN_INDEX to turnIndex,
        PARAM_TEXT_LENGTH to textLength,
    ),
)

internal fun AnalyticsHelper.logChatCardSaved(cardType: CardType, offeredCount: Int, savedCount: Int) = logEvent(
    type = EVENT_CHAT_CARD_SAVED,
    params = mapOf(
        PARAM_ONBOARDING to true,
        PARAM_CARD_TYPE to cardType.wire,
        PARAM_OFFERED_COUNT to offeredCount,
        PARAM_SAVED_COUNT to savedCount,
    ),
)

/** `feature:todo`와 공유하는 이름·파라미터다. [sizeAtCreation] null = 모름(0이 아니다). */
internal fun AnalyticsHelper.logTaskCreated(
    taskId: String,
    source: CardType,
    sizeAtCreation: Int?,
    titleLength: Int,
    parentId: String?,
) = logEvent(
    type = EVENT_TASK_CREATED,
    params = mapOf(
        PARAM_ONBOARDING to true,
        PARAM_TASK_ID to taskId,
        PARAM_SOURCE to source.taskSource,
        PARAM_SIZE_AT_CREATION to sizeAtCreation,
        PARAM_TITLE_LENGTH to titleLength,
        PARAM_PARENT_ID to parentId,
    ),
)

/** 온보딩 쪼개기 카드는 갈아 끼우는 경로가 없어 `regenerated`가 언제나 false다. */
internal fun AnalyticsHelper.logTaskSplitSaved(taskId: String, subtaskCount: Int) = logEvent(
    type = EVENT_TASK_SPLIT_SAVED,
    params = mapOf(
        PARAM_ONBOARDING to true,
        PARAM_TASK_ID to taskId,
        PARAM_SUBTASK_COUNT to subtaskCount,
        PARAM_REGENERATED to false,
    ),
)

private const val EVENT_ONBOARDING_CHAT_ENTERED = "onboarding_chat_entered"
private const val EVENT_ONBOARDING_COMPLETED = "onboarding_completed"
private const val EVENT_CHAT_AI_FAILED = "chat_ai_failed"
private const val EVENT_CHAT_AI_THUMBS_UP = "chat_ai_thumbs_up"
private const val EVENT_CHAT_TURN_SENT = "chat_turn_sent"
private const val EVENT_CHAT_CARD_SAVED = "chat_card_saved"
private const val EVENT_TASK_CREATED = "task_created"
private const val EVENT_TASK_SPLIT_SAVED = "task_split_saved"

private const val PARAM_ONBOARDING = "onboarding"
private const val PARAM_SAVED_COUNT = "saved_count"
private const val PARAM_ELAPSED_MS = "elapsed_ms"
private const val PARAM_STATUS = "status"
private const val PARAM_HTTP_CODE = "http_code"
private const val PARAM_TURN_INDEX = "turn_index"
private const val PARAM_TEXT_LENGTH = "text_length"
private const val PARAM_CARD_TYPE = "card_type"
private const val PARAM_OFFERED_COUNT = "offered_count"
private const val PARAM_TASK_ID = "task_id"
private const val PARAM_PARENT_ID = "parent_id"
private const val PARAM_SOURCE = "source"
private const val PARAM_SIZE_AT_CREATION = "size_at_creation"
private const val PARAM_TITLE_LENGTH = "title_length"
private const val PARAM_SUBTASK_COUNT = "subtask_count"
private const val PARAM_REGENERATED = "regenerated"
