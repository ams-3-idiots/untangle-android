package com.untangle.feature.chat.presentation

import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.network.error.HttpResponseStatus
import com.untangle.feature.chat.domain.model.ChatOutcome

/**
 * 이벤트 이름·파라미터 키·wire 값의 단일 출처. 세 제약이 이 파일의 형태를 정한다.
 * - **enum `.name`을 싣지 않는다** — 심볼 리네임이 리포트의 값을 조용히 바꾼다. 도메인 → wire 변환은
 *   아래 `when`/`val wire`가 유일한 지점이고, 새 분기는 컴파일 에러로 드러난다.
 * - **사용자가 쓴 문자열은 파라미터에 담지 않는다** — 제목·메모·덤프 원문 대신 길이·개수만.
 * - **iOS와 공유하는 계약이다** — 같은 이름·같은 파라미터로 심어야 BigQuery에서 두 플랫폼이 합쳐진다.
 *
 * null 파라미터는 전송에서 빠져 "모름"을 뜻한다(0과 구분된다). `elapsed_ms`는 그 이벤트가 닫는
 * 단위의 지속 시간이고 기계 시간(AI 왕복)은 `latency_ms`로 이름을 나눠 사람 시간과 섞지 않는다.
 * `_shown`으로 끝나는 이벤트는 화면에 떴다는 뜻이라 stale 결과를 떨구는 reveal 가드 **뒤**에서만
 * 찍는다(`brain_dump_result`는 "응답이 도착했다"는 전송 사실이라 반대로 가드 앞이다).
 */

internal enum class SplitTrigger(val wire: String) {
    Candidate("candidate"),
    EditSheet("edit_sheet"),
    WriteFirst("write_first"),
}

internal enum class CandidateTrigger(val wire: String) {
    EntryPolicy("entry_policy"),
    AfterSave("after_save"),
}

internal enum class TaskSource(val wire: String) {
    AiDump("ai_dump"),
    AiSplit("ai_split"),
    AiQuickAdd("ai_quick_add"),
    AiSuggest("ai_suggest"),
    SplitTarget("split_target"),
}

internal fun ChatMode.wireName(): String = when (this) {
    ChatMode.None -> "none"
    ChatMode.BrainDump -> "brain_dump"
    ChatMode.Split -> "split"
    ChatMode.QuickAdd -> "quick_add"
    ChatMode.WhatNow -> "what_now"
}

/** [ChatMode.None]은 커밋 경로가 없다 — `when` 망라를 채우는 자리다. */
internal fun ChatMode.committedTaskSource(): TaskSource = when (this) {
    ChatMode.BrainDump, ChatMode.None -> TaskSource.AiDump
    ChatMode.Split -> TaskSource.AiSplit
    ChatMode.QuickAdd -> TaskSource.AiQuickAdd
    ChatMode.WhatNow -> TaskSource.AiSuggest
}

/**
 * [ChatViewModel]이 사용자 문구를 고르는 분기와 **같은 분기** — 한쪽만 고치면 화면과 로그가 다른
 * 이야기를 한다. 원본 코드는 `http_code`가 따로 싣는다(5xx 안에서 503과 500은 다음 행동이 다르다).
 * 아래 [ChatOutcome.Failure] 오버로드도 같은 규율이다 — 두 분기의 순서와 갈림점이 같아야 한다.
 */
internal fun HttpResponseStatus?.wireName(): String = when {
    this == null -> "offline"
    code == 429 -> "rate_limited"
    code in 500..599 -> "server_error"
    code == 400 || code == 422 -> "invalid_request"
    code == 404 -> "session_expired"
    code == 401 || code == 403 -> "unauthorized"
    else -> "unknown"
}

internal fun ChatOutcome.Failure.wireName(): String =
    if (quotaExceeded) "quota_exceeded" else status.wireName()

/** [HttpResponseStatus.Unknown]의 -1은 코드가 아니라 "모델에 없음"이라 싣지 않는다. */
private fun HttpResponseStatus?.httpCodeOrNull(): Long? = this?.code?.takeIf { it > 0 }?.toLong()

internal fun AnalyticsHelper.logOnboardingChatEntered() = logEvent(EVENT_ONBOARDING_CHAT_ENTERED)

/** 진입 기록과 달리 **완주**한 사람만 센다. */
internal fun AnalyticsHelper.logOnboardingCompleted(savedCount: Int, elapsedMs: Long?) = logEvent(
    type = EVENT_ONBOARDING_COMPLETED,
    params = mapOf(
        PARAM_SAVED_COUNT to savedCount,
        PARAM_ELAPSED_MS to elapsedMs,
    ),
)

internal fun AnalyticsHelper.logBrainDumpSubmitted(
    onboarding: Boolean,
    inputLength: Int,
    elapsedMs: Long,
) = logEvent(
    type = EVENT_BRAIN_DUMP_SUBMITTED,
    params = mapOf(
        PARAM_ONBOARDING to onboarding,
        PARAM_INPUT_LENGTH to inputLength,
        PARAM_ELAPSED_MS to elapsedMs,
    ),
)

internal fun AnalyticsHelper.logBrainDumpResult(
    onboarding: Boolean,
    extractedCount: Int,
    latencyMs: Long,
) = logEvent(
    type = EVENT_BRAIN_DUMP_RESULT,
    params = mapOf(
        PARAM_ONBOARDING to onboarding,
        PARAM_EXTRACTED_COUNT to extractedCount,
        PARAM_LATENCY_MS to latencyMs,
    ),
)

internal fun AnalyticsHelper.logChatAiFailed(
    onboarding: Boolean,
    mode: ChatMode,
    status: HttpResponseStatus?,
) = logEvent(
    type = EVENT_CHAT_AI_FAILED,
    params = mapOf(
        PARAM_ONBOARDING to onboarding,
        PARAM_MODE to mode.wireName(),
        PARAM_STATUS to status.wireName(),
        PARAM_HTTP_CODE to status.httpCodeOrNull(),
    ),
)

/**
 * 노출 1회 = 이 이벤트 1건 + 후보 수만큼의 [logSplitCandidateImpression]. GA4에 배열 파라미터가 없어
 * 후보별 사실은 행을 나눠야 하고, 그러면 노출 **횟수**를 셀 이름이 따로 필요하다 — 둘을
 * [impressionId]가 묶는다.
 */
internal fun AnalyticsHelper.logSplitCandidatesShown(
    onboarding: Boolean,
    impressionId: String,
    candidateCount: Int,
    trigger: CandidateTrigger,
) = logEvent(
    type = EVENT_SPLIT_CANDIDATES_SHOWN,
    params = mapOf(
        PARAM_ONBOARDING to onboarding,
        PARAM_IMPRESSION_ID to impressionId,
        PARAM_CANDIDATE_COUNT to candidateCount,
        PARAM_TRIGGER to trigger.wire,
    ),
)

/**
 * **고르지 않은 후보가 남기는 유일한 흔적** — 선택되지 않은 할 일은 DB에 아무것도 남기지 않으므로
 * 이 행이 없으면 대조군을 사후에 만들 수 없다.
 */
internal fun AnalyticsHelper.logSplitCandidateImpression(
    onboarding: Boolean,
    impressionId: String,
    index: Int,
    taskId: String,
    sizeAtCreation: Int?,
    subtaskCount: Int,
) = logEvent(
    type = EVENT_SPLIT_CANDIDATE_IMPRESSION,
    params = mapOf(
        PARAM_ONBOARDING to onboarding,
        PARAM_IMPRESSION_ID to impressionId,
        PARAM_CANDIDATE_INDEX to index,
        PARAM_TASK_ID to taskId,
        PARAM_SIZE_AT_CREATION to sizeAtCreation,
        PARAM_SUBTASK_COUNT to subtaskCount,
    ),
)

internal fun AnalyticsHelper.logSplitStarted(
    onboarding: Boolean,
    taskId: String?,
    trigger: SplitTrigger,
) = logEvent(
    type = EVENT_SPLIT_STARTED,
    params = mapOf(
        PARAM_ONBOARDING to onboarding,
        PARAM_TASK_ID to taskId,
        PARAM_TRIGGER to trigger.wire,
    ),
)

/**
 * 이것 없이는 던져진 질문 수를 셀 수 없고 답하지 않고 떠난 마지막 질문은 흔적조차 남지 않는다.
 * [questionIndex]는 [logSplitQuestionAnswered]와 **같은 축**(그 대화에서 몇 번째로 뜬 질문인가)이라
 * 두 이벤트가 (task_id, question_index)로 조인된다 — 답이 없는 index가 곧 이탈 지점이다.
 * [optionCount] 0은 결측이 아니라 "선택지 없이 물었다"는 사실이다.
 */
internal fun AnalyticsHelper.logSplitQuestionShown(
    onboarding: Boolean,
    taskId: String?,
    questionIndex: Int,
    optionCount: Int,
) = logEvent(
    type = EVENT_SPLIT_QUESTION_SHOWN,
    params = mapOf(
        PARAM_ONBOARDING to onboarding,
        PARAM_TASK_ID to taskId,
        PARAM_QUESTION_INDEX to questionIndex,
        PARAM_OPTION_COUNT to optionCount,
    ),
)

/**
 * [elapsedMs]는 시작부터 **여기까지** — 저장 시각까지 재는 [logTaskSplitSaved]와 달리 사용자의 검토
 * 시간이 섞이지 않는다("AI가 얼마 만에 수렴했나"와 "사람이 얼마나 들여다봤나"는 다른 수치다).
 */
internal fun AnalyticsHelper.logSplitResultShown(
    onboarding: Boolean,
    taskId: String?,
    stepCount: Int,
    questionCount: Int,
    elapsedMs: Long?,
) = logEvent(
    type = EVENT_SPLIT_RESULT_SHOWN,
    params = mapOf(
        PARAM_ONBOARDING to onboarding,
        PARAM_TASK_ID to taskId,
        PARAM_STEP_COUNT to stepCount,
        PARAM_QUESTION_COUNT to questionCount,
        PARAM_ELAPSED_MS to elapsedMs,
    ),
)

/**
 * [questionIndex] = **보낼 때 화면에 있던 질문의 번호**. 단계가 이미 나온 뒤의 추가 입력은 직전
 * 번호를 그대로 달고 오므로, 조인은 (task_id, question_index)당 가장 이른 답을 취한다.
 */
internal fun AnalyticsHelper.logSplitQuestionAnswered(
    onboarding: Boolean,
    taskId: String?,
    questionIndex: Int,
    fromOption: Boolean,
    elapsedMs: Long,
) = logEvent(
    type = EVENT_SPLIT_QUESTION_ANSWERED,
    params = mapOf(
        PARAM_ONBOARDING to onboarding,
        PARAM_TASK_ID to taskId,
        PARAM_QUESTION_INDEX to questionIndex,
        PARAM_INPUT_TYPE to if (fromOption) INPUT_TYPE_OPTION else INPUT_TYPE_FREEFORM,
        PARAM_ELAPSED_MS to elapsedMs,
    ),
)

/** [sawResult]가 "AI가 끝내 단계를 못 냈다"와 "단계를 봤지만 담지 않았다"를 가른다. */
internal fun AnalyticsHelper.logSplitAbandoned(
    onboarding: Boolean,
    taskId: String?,
    lastQuestionIndex: Int,
    sawResult: Boolean,
    elapsedMs: Long,
) = logEvent(
    type = EVENT_SPLIT_ABANDONED,
    params = mapOf(
        PARAM_ONBOARDING to onboarding,
        PARAM_TASK_ID to taskId,
        PARAM_LAST_QUESTION_INDEX to lastQuestionIndex,
        PARAM_STAGE to if (sawResult) STAGE_RESULT else STAGE_QUESTION,
        PARAM_ELAPSED_MS to elapsedMs,
    ),
)

internal fun AnalyticsHelper.logTaskSplitSaved(
    onboarding: Boolean,
    taskId: String?,
    subtaskCount: Int,
    elapsedMs: Long?,
    regenerated: Boolean,
) = logEvent(
    type = EVENT_TASK_SPLIT_SAVED,
    params = mapOf(
        PARAM_ONBOARDING to onboarding,
        PARAM_TASK_ID to taskId,
        PARAM_SUBTASK_COUNT to subtaskCount,
        PARAM_ELAPSED_MS to elapsedMs,
        PARAM_REGENERATED to regenerated,
    ),
)

/** [sizeAtCreation]은 생성 시점의 예상 시간 — 남은 시간은 렌더 때 계산되므로 이 값만이 원본이다. */
internal fun AnalyticsHelper.logTaskCreated(
    onboarding: Boolean,
    taskId: String,
    source: TaskSource,
    sizeAtCreation: Int?,
    titleLength: Int,
    parentId: String?,
) = logEvent(
    type = EVENT_TASK_CREATED,
    params = mapOf(
        PARAM_ONBOARDING to onboarding,
        PARAM_TASK_ID to taskId,
        PARAM_SOURCE to source.wire,
        PARAM_SIZE_AT_CREATION to sizeAtCreation,
        PARAM_TITLE_LENGTH to titleLength,
        PARAM_PARENT_ID to parentId,
    ),
)

private const val EVENT_ONBOARDING_CHAT_ENTERED = "onboarding_chat_entered"
private const val EVENT_ONBOARDING_COMPLETED = "onboarding_completed"
private const val EVENT_BRAIN_DUMP_SUBMITTED = "brain_dump_submitted"
private const val EVENT_BRAIN_DUMP_RESULT = "brain_dump_result"
private const val EVENT_CHAT_AI_FAILED = "chat_ai_failed"
private const val EVENT_SPLIT_CANDIDATES_SHOWN = "split_candidates_shown"
private const val EVENT_SPLIT_CANDIDATE_IMPRESSION = "split_candidate_impression"
private const val EVENT_SPLIT_STARTED = "split_started"
private const val EVENT_SPLIT_QUESTION_SHOWN = "split_question_shown"
private const val EVENT_SPLIT_RESULT_SHOWN = "split_result_shown"
private const val EVENT_SPLIT_QUESTION_ANSWERED = "split_question_answered"
private const val EVENT_SPLIT_ABANDONED = "split_abandoned"
private const val EVENT_TASK_SPLIT_SAVED = "task_split_saved"
private const val EVENT_TASK_CREATED = "task_created"

private const val PARAM_ONBOARDING = "onboarding"
private const val PARAM_SAVED_COUNT = "saved_count"
private const val PARAM_ELAPSED_MS = "elapsed_ms"
private const val PARAM_LATENCY_MS = "latency_ms"
private const val PARAM_INPUT_LENGTH = "input_length"
private const val PARAM_EXTRACTED_COUNT = "extracted_count"
private const val PARAM_MODE = "mode"
private const val PARAM_STATUS = "status"
private const val PARAM_HTTP_CODE = "http_code"
private const val PARAM_IMPRESSION_ID = "impression_id"
private const val PARAM_CANDIDATE_COUNT = "candidate_count"
private const val PARAM_CANDIDATE_INDEX = "candidate_index"
private const val PARAM_TRIGGER = "trigger"
private const val PARAM_TASK_ID = "task_id"
private const val PARAM_PARENT_ID = "parent_id"
private const val PARAM_SIZE_AT_CREATION = "size_at_creation"
private const val PARAM_SUBTASK_COUNT = "subtask_count"
private const val PARAM_TITLE_LENGTH = "title_length"
private const val PARAM_SOURCE = "source"
private const val PARAM_QUESTION_INDEX = "question_index"
private const val PARAM_QUESTION_COUNT = "question_count"
private const val PARAM_OPTION_COUNT = "option_count"
private const val PARAM_STEP_COUNT = "step_count"
private const val PARAM_LAST_QUESTION_INDEX = "last_question_index"
private const val PARAM_INPUT_TYPE = "input_type"
private const val PARAM_STAGE = "stage"
private const val PARAM_REGENERATED = "regenerated"

private const val INPUT_TYPE_OPTION = "option"
private const val INPUT_TYPE_FREEFORM = "freeform"
private const val STAGE_QUESTION = "question"
private const val STAGE_RESULT = "result"
