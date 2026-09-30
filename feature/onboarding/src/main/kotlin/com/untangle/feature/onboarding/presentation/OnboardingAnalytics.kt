package com.untangle.feature.onboarding.presentation

import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.network.error.httpCodeOrNull
import com.untangle.feature.onboarding.domain.model.ChatOutcome
import com.untangle.feature.onboarding.domain.model.CreatedTask
import com.untangle.feature.onboarding.domain.model.TurnOutcome
import com.untangle.feature.onboarding.domain.model.ChatTurn
import com.untangle.feature.onboarding.domain.model.ReportType
import com.untangle.feature.onboarding.presentation.contract.constants.OnboardingPick

/*
 * 이벤트 이름·파라미터 키·wire 값은 feature:chat·iOS와 글자 단위로 같아야 BigQuery에서 합쳐진다.
 * 도메인 값은 `.name`이 아니라 선언된 값(`msg`·상수)만 싣고, 사용자가 쓴 문자열은 길이·개수로만 싣는다.
 */

internal const val TTI_TURN = "chat:turn"

/** `card_type`과 그 카드가 만든 할 일의 `task_created.source`는 같은 값이다. */
internal enum class CardType(val wire: String) {
    Dump(SOURCE_DUMP),
    Split(SOURCE_SPLIT),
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
        PARAM_STATUS to if (failure.quotaExceeded) STATUS_QUOTA_EXCEEDED else failure.status?.msg ?: STATUS_OFFLINE,
        PARAM_HTTP_CODE to failure.status.httpCodeOrNull(),
    ),
)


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

internal fun AnalyticsHelper.logTaskCreated(task: CreatedTask, source: CardType?) = logEvent(
    type = EVENT_TASK_CREATED,
    params = mapOf(
        PARAM_ONBOARDING to true,
        PARAM_TASK_ID to task.id,
        PARAM_IS_SAMPLE to false,
        PARAM_SOURCE to source?.wire,
        PARAM_SIZE_AT_CREATION to task.estimatedMinutes,
        PARAM_TITLE_LENGTH to task.titleLength,
        PARAM_PARENT_ID to task.parentId,
        PARAM_MEMO_LENGTH to task.memoLength,
    ),
)

internal fun AnalyticsHelper.logTaskSplitSaved(taskId: String, subtaskCount: Int) = logEvent(
    type = EVENT_TASK_SPLIT_SAVED,
    params = mapOf(
        PARAM_ONBOARDING to true,
        PARAM_TASK_ID to taskId,
        PARAM_IS_SAMPLE to false,
        PARAM_SUBTASK_COUNT to subtaskCount,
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
private const val PARAM_IS_SAMPLE = "is_sample"
private const val PARAM_MEMO_LENGTH = "memo_length"
private const val PARAM_PARENT_ID = "parent_id"
private const val PARAM_SOURCE = "source"
private const val PARAM_SIZE_AT_CREATION = "size_at_creation"
private const val PARAM_TITLE_LENGTH = "title_length"
private const val PARAM_SUBTASK_COUNT = "subtask_count"

private const val STATUS_OFFLINE = "offline"
private const val STATUS_QUOTA_EXCEEDED = "quota_exceeded"

private const val SOURCE_DUMP = "dump"
private const val SOURCE_SPLIT = "split"

internal fun AnalyticsHelper.logChatTurnReceived(turn: ChatTurn, sessionId: String, turnIndex: Int) = logEvent(
    type = EVENT_CHAT_TURN_RECEIVED,
    params = mapOf(
        PARAM_ONBOARDING to true,
        PARAM_TYPE to turn.responseType.wire,
        PARAM_TASK_COUNT to ((turn as? ChatTurn.Tasks)?.tasks?.size ?: 0),
        PARAM_SESSION_ID to sessionId,
        PARAM_TURN_INDEX to turnIndex,
    ),
)

internal fun AnalyticsHelper.logChatAiThumbsUp(sessionId: String?, turnIndex: Int?) = logEvent(
    type = EVENT_CHAT_AI_THUMBS_UP,
    params = mapOf(
        PARAM_ONBOARDING to true,
        PARAM_SESSION_ID to sessionId,
        PARAM_TURN_INDEX to turnIndex,
    ),
)

internal fun AnalyticsHelper.logChatReportSubmitted(sessionId: String?, turnIndex: Int?, reportType: ReportType) = logEvent(
    type = EVENT_CHAT_REPORT_SUBMITTED,
    params = mapOf(
        PARAM_ONBOARDING to true,
        PARAM_SESSION_ID to sessionId,
        PARAM_TURN_INDEX to turnIndex,
        PARAM_REPORT_TYPE to when (reportType) {
            ReportType.INACCURATE -> "INACCURATE"
            ReportType.INCOMPLETE_RESPONSE -> "INCOMPLETE_RESPONSE"
            ReportType.CONTENT_REPORT -> "CONTENT_REPORT"
            ReportType.OTHER -> "OTHER"
        },
    ),
)

private const val EVENT_CHAT_TURN_RECEIVED = "chat_turn_received"
private const val EVENT_CHAT_REPORT_SUBMITTED = "chat_report_submitted"
private const val PARAM_TYPE = "type"
private const val PARAM_TASK_COUNT = "task_count"
private const val PARAM_SESSION_ID = "session_id"
private const val PARAM_REPORT_TYPE = "report_type"

internal fun AnalyticsHelper.logOnboardingPick(pick: OnboardingPick?, textLength: Int) = logEvent(
    type = "onboarding_pick",
    params = mapOf(PARAM_ONBOARDING to true, "choice" to (pick?.wire ?: "custom"), PARAM_TEXT_LENGTH to textLength),
)

internal fun TurnOutcome.cardTypeOrNull(): CardType? = when (this) {
    TurnOutcome.DUMPED -> CardType.Dump
    TurnOutcome.SPLIT -> CardType.Split
    TurnOutcome.UNKNOWN -> null
}
