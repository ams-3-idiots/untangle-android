package com.untangle.feature.chat.presentation

import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.network.error.HttpResponseStatus
import com.untangle.core.network.error.httpCodeOrNull
import com.untangle.feature.chat.domain.model.ChatOutcome

/**
 * 이벤트 이름·파라미터 키·wire 값의 단일 출처. 세 제약이 이 파일의 형태를 정한다.
 * - **enum `.name`을 싣지 않는다** — 심볼 리네임이 리포트의 값을 조용히 바꾼다. 도메인 → wire 변환은
 *   아래 `when`이 유일한 지점이다.
 * - **사용자가 쓴 문자열은 파라미터에 담지 않는다** — 제목·메모·대화 원문 대신 길이·개수만.
 * - **iOS와 공유하는 계약이다** — 같은 이름·같은 파라미터로 심어야 BigQuery에서 두 플랫폼이 합쳐진다.
 *
 * null 파라미터는 전송에서 빠져 "모름"을 뜻한다(0과 구분된다). `elapsed_ms`는 그 이벤트가 닫는
 * 단위의 지속 시간이다.
 */

/**
 * 챗이 낸 카드의 종류이자 그 카드가 만든 할 일의 출처 — 한 자리에서 짝지어 둔다(둘이 갈리면
 * `chat_card_saved`로 센 저장과 `task_created`로 센 항목이 다른 분류로 흩어진다).
 */
internal enum class CardType(val wire: String, val taskSource: String) {
    Dump("dump", "ai_dump"),
    Split("split", "ai_split"),
}

/**
 * [ChatViewModel]이 사용자 문구를 고르는 분기와 **같은 분기** — 한쪽만 고치면 화면과 로그가 다른
 * 이야기를 한다. 원본 코드는 `http_code`가 따로 싣는다(5xx 안에서 503과 500은 다음 행동이 다르다).
 */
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

/** 진입 기록과 달리 **완주**한 사람만 센다. */
internal fun AnalyticsHelper.logOnboardingCompleted(savedCount: Int, elapsedMs: Long?) = logEvent(
    type = EVENT_ONBOARDING_COMPLETED,
    params = mapOf(
        PARAM_SAVED_COUNT to savedCount,
        PARAM_ELAPSED_MS to elapsedMs,
    ),
)

internal fun AnalyticsHelper.logChatAiFailed(
    onboarding: Boolean,
    failure: ChatOutcome.Failure,
) = logEvent(
    type = EVENT_CHAT_AI_FAILED,
    params = mapOf(
        PARAM_ONBOARDING to onboarding,
        PARAM_STATUS to failure.wireName(),
        PARAM_HTTP_CODE to failure.status.httpCodeOrNull(),
    ),
)

/**
 * 대화량 지표의 분모 — 응답이 아니라 **전송**을 센다. 실패한 턴도 남아야 `chat_ai_failed`와 짝지어
 * 성공률이 나오고, 그래서 응답 종류는 싣지 않는다(보내는 시점엔 아직 모른다 — 무엇이 왔는지는
 * `chat_card_saved`의 `card_type`이 답한다). 세션당 대화 수는 [turnIndex]의 세션별 max로 센다.
 */
internal fun AnalyticsHelper.logChatTurnSent(
    onboarding: Boolean,
    turnIndex: Int,
    textLength: Int,
) = logEvent(
    type = EVENT_CHAT_TURN_SENT,
    params = mapOf(
        PARAM_ONBOARDING to onboarding,
        PARAM_TURN_INDEX to turnIndex,
        PARAM_TEXT_LENGTH to textLength,
    ),
)

/**
 * "챗이 낸 제안 중 얼마가 기기로 갔나" — 카드 한 장이 한 행이다. 쪼개기 카드는 저장 때 고르는
 * 단계가 없어 [offeredCount]와 [savedCount]가 같다(빼는 쪽으로 고르는 것은 쏟아내기 카드뿐).
 */
internal fun AnalyticsHelper.logChatCardSaved(
    onboarding: Boolean,
    cardType: CardType,
    offeredCount: Int,
    savedCount: Int,
) = logEvent(
    type = EVENT_CHAT_CARD_SAVED,
    params = mapOf(
        PARAM_ONBOARDING to onboarding,
        PARAM_CARD_TYPE to cardType.wire,
        PARAM_OFFERED_COUNT to offeredCount,
        PARAM_SAVED_COUNT to savedCount,
    ),
)

/**
 * 기기에 **새로 생긴** 행마다 1회 — `feature:todo`와 공유하는 이름·파라미터라 두 출처의 생성이 한
 * 리포트에서 합쳐진다. 파라미터는 언제나 그 행 자신을 설명한다: 하위 단계의 [sizeAtCreation]은
 * 자기 예상 시간이지 부모의 것이 아니고, 카드에 그 축이 없으면 `null`(**모른다**, 0이 아니다)이다.
 *
 * [source]는 만든 경로이고 부모 유무는 [parentId]가 말한다 — 그래서 쪼개기 하위 단계도 `subtask`가
 * 아니라 `ai_split`이다(그러지 않으면 AI가 만든 단계와 사람이 손으로 더한 단계가 한 값에 섞인다).
 */
internal fun AnalyticsHelper.logTaskCreated(
    onboarding: Boolean,
    taskId: String,
    source: CardType,
    sizeAtCreation: Int?,
    titleLength: Int,
    parentId: String?,
) = logEvent(
    type = EVENT_TASK_CREATED,
    params = mapOf(
        PARAM_ONBOARDING to onboarding,
        PARAM_TASK_ID to taskId,
        PARAM_SOURCE to source.taskSource,
        PARAM_SIZE_AT_CREATION to sizeAtCreation,
        PARAM_TITLE_LENGTH to titleLength,
        PARAM_PARENT_ID to parentId,
    ),
)

/**
 * North Star — 할 일 하나가 시작 가능한 크기로 갈라져 기기에 앉은 사건. [taskId]는 쪼갠 **부모**이고
 * 하위 단계 각각은 `task_created`가 따로 센다.
 */
internal fun AnalyticsHelper.logTaskSplitSaved(
    onboarding: Boolean,
    taskId: String,
    subtaskCount: Int,
) = logEvent(
    type = EVENT_TASK_SPLIT_SAVED,
    params = mapOf(
        PARAM_ONBOARDING to onboarding,
        PARAM_TASK_ID to taskId,
        PARAM_SUBTASK_COUNT to subtaskCount,
    ),
)

/** [taskId]는 [더 쪼개기]를 누른 카드의 부모다. */
internal fun AnalyticsHelper.logChatSplitMoreTapped(onboarding: Boolean, taskId: String) = logEvent(
    type = EVENT_CHAT_SPLIT_MORE_TAPPED,
    params = mapOf(
        PARAM_ONBOARDING to onboarding,
        PARAM_TASK_ID to taskId,
    ),
)

private const val EVENT_ONBOARDING_CHAT_ENTERED = "onboarding_chat_entered"
private const val EVENT_ONBOARDING_COMPLETED = "onboarding_completed"
private const val EVENT_CHAT_AI_FAILED = "chat_ai_failed"
private const val EVENT_CHAT_TURN_SENT = "chat_turn_sent"
private const val EVENT_CHAT_CARD_SAVED = "chat_card_saved"
private const val EVENT_TASK_CREATED = "task_created"
private const val EVENT_TASK_SPLIT_SAVED = "task_split_saved"
private const val EVENT_CHAT_SPLIT_MORE_TAPPED = "chat_split_more_tapped"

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
