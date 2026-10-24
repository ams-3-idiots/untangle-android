package com.untangle.feature.chat

import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.network.error.httpCodeOrNull
import com.untangle.core.stt.VoiceFailure
import com.untangle.feature.chat.domain.model.ChatOutcome
import com.untangle.feature.chat.domain.model.CreatedTask
import com.untangle.feature.chat.domain.model.TurnOutcome
import com.untangle.feature.chat.domain.model.ChatTurn
import com.untangle.feature.chat.domain.model.ReportType

/**
 * 이벤트 이름·파라미터 키·wire 값의 단일 출처. 세 제약이 이 파일의 형태를 정한다.
 * - **enum `.name`을 싣지 않는다** — 심볼 리네임이 리포트의 값을 조용히 바꾼다. 선언된 값(`msg`·상수)만 싣는다.
 * - **사용자가 쓴 문자열은 파라미터에 담지 않는다** — 제목·메모·대화 원문 대신 길이·개수만.
 * - **iOS와 공유하는 계약이다** — 같은 이름·같은 파라미터로 심어야 BigQuery에서 두 플랫폼이 합쳐진다.
 *
 * null 파라미터는 전송에서 빠져 "모름"을 뜻한다(0과 구분된다). `onboarding`은 온보딩 챗이 없어 늘
 * `false`지만, First value·Engaged의 `onboarding = false` 필터가 읽으므로 싣는다.
 */

/** `card_type`과 그 카드가 만든 할 일의 `task_created.source`는 같은 값이다. */
internal enum class CardType(val wire: String) {
    Dump(SOURCE_DUMP),
    Split(SOURCE_SPLIT),
}

internal fun AnalyticsHelper.logChatAiFailed(failure: ChatOutcome.Failure) = logEvent(
    type = EVENT_CHAT_AI_FAILED,
    params = mapOf(
        PARAM_ONBOARDING to false,
        PARAM_STATUS to if (failure.quotaExceeded) STATUS_QUOTA_EXCEEDED else failure.status?.msg ?: STATUS_OFFLINE,
        PARAM_HTTP_CODE to failure.status.httpCodeOrNull(),
    ),
)

/**
 * 전송 시도마다 1회 — 실패한 턴도 분모에 남긴다. 번호는 로컬 대화에서 1부터 센다. [textLength]는 할 일 토큰을
 * 뺀 입력 글의 길이다(토큰 하나가 45자라 섞으면 칩이 글로 잡힌다).
 */
internal fun AnalyticsHelper.logChatTurnSent(
    turnIndex: Int,
    textLength: Int,
    taskChipCount: Int,
) = logEvent(
    type = EVENT_CHAT_TURN_SENT,
    params = mapOf(
        PARAM_ONBOARDING to false,
        PARAM_TURN_INDEX to turnIndex,
        PARAM_TEXT_LENGTH to textLength,
        PARAM_TASK_CHIP_COUNT to taskChipCount,
    ),
)

/**
 * "챗이 낸 제안 중 얼마가 기기로 갔나" — 카드 한 장이 한 행이다. 쪼개기 카드는 저장 때 고르는
 * 단계가 없어 [offeredCount]와 [savedCount]가 같다(빼는 쪽으로 고르는 것은 쏟아내기 카드뿐).
 */
internal fun AnalyticsHelper.logChatCardSaved(
    cardType: CardType,
    offeredCount: Int,
    savedCount: Int,
) = logEvent(
    type = EVENT_CHAT_CARD_SAVED,
    params = mapOf(
        PARAM_ONBOARDING to false,
        PARAM_CARD_TYPE to cardType.wire,
        PARAM_OFFERED_COUNT to offeredCount,
        PARAM_SAVED_COUNT to savedCount,
    ),
)

internal fun AnalyticsHelper.logTaskCreated(task: CreatedTask, source: CardType?) = logEvent(
    type = EVENT_TASK_CREATED,
    params = mapOf(
        PARAM_ONBOARDING to false,
        PARAM_TASK_ID to task.id,
        PARAM_IS_SAMPLE to false,
        PARAM_SOURCE to source?.wire,
        PARAM_SIZE_AT_CREATION to task.estimatedMinutes,
        PARAM_TITLE_LENGTH to task.titleLength,
        PARAM_PARENT_ID to task.parentId,
        PARAM_MEMO_LENGTH to task.memoLength,
    ),
)

/**
 * North Star — 할 일 하나가 시작 가능한 크기로 갈라져 기기에 앉은 사건. [taskId]는 쪼갠 **부모**이고
 * 하위 단계 각각은 `task_created`가 따로 센다.
 */
internal fun AnalyticsHelper.logTaskSplitSaved(
    taskId: String,
    subtaskCount: Int,
) = logEvent(
    type = EVENT_TASK_SPLIT_SAVED,
    params = mapOf(
        PARAM_ONBOARDING to false,
        PARAM_TASK_ID to taskId,
        PARAM_IS_SAMPLE to false,
        PARAM_SUBTASK_COUNT to subtaskCount,
    ),
)

/** [taskId]는 [더 쪼개기]를 누른 카드의 부모다. */
internal fun AnalyticsHelper.logChatSplitMoreTapped(taskId: String) = logEvent(
    type = EVENT_CHAT_SPLIT_MORE_TAPPED,
    params = mapOf(
        PARAM_ONBOARDING to false,
        PARAM_TASK_ID to taskId,
        PARAM_IS_SAMPLE to false,
    ),
)

private const val EVENT_CHAT_AI_FAILED = "chat_ai_failed"
private const val EVENT_CHAT_TURN_SENT = "chat_turn_sent"
private const val EVENT_CHAT_CARD_SAVED = "chat_card_saved"
private const val EVENT_TASK_CREATED = "task_created"
private const val EVENT_TASK_SPLIT_SAVED = "task_split_saved"
private const val EVENT_CHAT_SPLIT_MORE_TAPPED = "chat_split_more_tapped"

private const val PARAM_ONBOARDING = "onboarding"
private const val PARAM_SAVED_COUNT = "saved_count"
private const val PARAM_STATUS = "status"
private const val PARAM_HTTP_CODE = "http_code"
private const val PARAM_TURN_INDEX = "turn_index"
private const val PARAM_TEXT_LENGTH = "text_length"
private const val PARAM_TASK_CHIP_COUNT = "task_chip_count"
private const val PARAM_CARD_TYPE = "card_type"
private const val PARAM_OFFERED_COUNT = "offered_count"
private const val PARAM_TASK_ID = "task_id"

// 항상 false — chat은 세션 목록에서 샘플을 뺀다.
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

private const val EVENT_CHAT_AI_THUMBS_UP = "chat_ai_thumbs_up"

internal fun AnalyticsHelper.logChatTurnReceived(turn: ChatTurn, sessionId: String, turnIndex: Int) = logEvent(
    type = EVENT_CHAT_TURN_RECEIVED,
    params = mapOf(
        PARAM_ONBOARDING to false,
        PARAM_TYPE to turn.responseType.wire,
        PARAM_TASK_COUNT to ((turn as? ChatTurn.Tasks)?.tasks?.size ?: 0),
        PARAM_SESSION_ID to sessionId,
        PARAM_TURN_INDEX to turnIndex,
    ),
)

internal fun AnalyticsHelper.logChatAiThumbsUp(sessionId: String?, turnIndex: Int?) = logEvent(
    type = EVENT_CHAT_AI_THUMBS_UP,
    params = mapOf(
        PARAM_ONBOARDING to false,
        PARAM_SESSION_ID to sessionId,
        PARAM_TURN_INDEX to turnIndex,
    ),
)

internal fun AnalyticsHelper.logChatReportSubmitted(sessionId: String?, turnIndex: Int?, reportType: ReportType) = logEvent(
    type = EVENT_CHAT_REPORT_SUBMITTED,
    params = mapOf(
        PARAM_ONBOARDING to false,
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

internal enum class CardField(val wire: String) {
    Title("title"), Estimate("estimate"), Reminder("reminder"), Subtask("subtask"), Memo("memo"),
}

/** 빈 대화의 네모 칩 — 결과 카드가 아니라 진입이라 [CardType]과 어휘를 따로 둔다. iOS와 같은 값이다. */
internal enum class ChatChip(val wire: String) {
    Dump("dump"), Split("split"), Backlog("backlog"),
}

internal fun AnalyticsHelper.logChatChipTapped(chip: ChatChip) = logEvent(
    type = "chat_chip_tapped",
    params = mapOf(PARAM_ONBOARDING to false, "chip" to chip.wire),
)

internal fun AnalyticsHelper.logChatCardEdited(cardType: CardType, field: CardField) = logEvent(
    type = "chat_card_edited",
    params = mapOf(PARAM_ONBOARDING to false, PARAM_CARD_TYPE to cardType.wire, "field" to field.wire),
)

internal const val SOURCE_FAB = "fab"

internal fun AnalyticsHelper.logChatOpened(source: String) = logEvent(
    type = "chat_opened",
    params = mapOf("source" to source, PARAM_ONBOARDING to false),
)

internal fun AnalyticsHelper.logChatClosed(cardsSaved: Int) = logEvent(
    type = "chat_closed",
    params = mapOf("cards_saved" to cardsSaved),
)

internal fun TurnOutcome.cardTypeOrNull(): CardType? = when (this) {
    TurnOutcome.DUMPED -> CardType.Dump
    TurnOutcome.SPLIT -> CardType.Split
    TurnOutcome.UPDATED, TurnOutcome.UNKNOWN -> null
}

internal fun AnalyticsHelper.logCreatedSubtaskCompleted(task: CreatedTask) = logEvent(
    type = "task_status_changed",
    params = mapOf(
        PARAM_TASK_ID to task.id,
        PARAM_IS_SAMPLE to false,
        PARAM_PARENT_ID to task.parentId,
        PARAM_ONBOARDING to false,
        PARAM_SOURCE to SOURCE_SPLIT,
        PARAM_SIZE_AT_CREATION to task.estimatedMinutes,
        "from" to "active",
        "to" to "done",
        "is_split" to false,
        PARAM_SUBTASK_COUNT to 0,
        "completed_subtasks" to 0,
    ),
)

/** 휴지통만 `voice_input_failed`의 `cancelled`로 남기고, 탭 떠남·백그라운드·회전 취소는 남기지 않는다. */
internal fun AnalyticsHelper.logVoiceInputStarted() = logEvent(type = "voice_input_started")

internal fun AnalyticsHelper.logVoiceInputCompleted(textLength: Int) = logEvent(
    type = "voice_input_completed",
    params = mapOf(PARAM_TEXT_LENGTH to textLength),
)

/** `reason`은 실패 스낵바와 같은 분류다. 플랫폼 오류 코드는 싣지 않는다. */
internal fun AnalyticsHelper.logVoiceInputFailed(reason: VoiceFailure) = logEvent(
    type = "voice_input_failed",
    params = mapOf(
        "reason" to when (reason) {
            VoiceFailure.NoSpeech -> "no_speech"
            VoiceFailure.Network -> "network"
            VoiceFailure.Busy -> "busy"
            VoiceFailure.Other -> "other"
        },
    ),
)

internal fun AnalyticsHelper.logVoiceInputDiscarded() = logEvent(
    type = "voice_input_failed",
    params = mapOf("reason" to "cancelled"),
)

/** 묶음 하나에 패널이 처음 보일 때 1회 — 접었다 펴기·다시 보기는 세지 않는다. */
internal fun AnalyticsHelper.logQuestionBundleShown(questionCount: Int) = logEvent(
    type = "question_bundle_shown",
    params = mapOf(PARAM_QUESTION_COUNT to questionCount),
)

/** `answered_count`(직접 작성 포함) + `skipped_count`(답하지 않은 채 완료한 질문 포함) = `question_count`. */
internal fun AnalyticsHelper.logQuestionBundleSent(
    questionCount: Int,
    answeredCount: Int,
    writtenCount: Int,
) = logEvent(
    type = "question_bundle_sent",
    params = mapOf(
        PARAM_QUESTION_COUNT to questionCount,
        "answered_count" to answeredCount,
        "skipped_count" to questionCount - answeredCount,
        "written_count" to writtenCount,
    ),
)

internal fun AnalyticsHelper.logQuestionBundleClosed() = logEvent(type = "question_bundle_closed")

private const val PARAM_QUESTION_COUNT = "question_count"
