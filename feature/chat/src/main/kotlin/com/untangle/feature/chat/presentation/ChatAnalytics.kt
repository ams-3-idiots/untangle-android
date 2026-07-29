package com.untangle.feature.chat.presentation

import com.untangle.core.analytics.AnalyticsHelper
import com.untangle.core.network.error.HttpResponseStatus

/**
 * 이 슬라이스가 내보내는 제품 이벤트의 택소노미 — 이름·파라미터 키·wire 값이 전부 이 파일 안에 있다.
 *
 * 세 제약이 형태를 정한다.
 * - **enum `.name`을 싣지 않는다.** 심볼 리네임이 리포트의 값을 조용히 바꾼다. 도메인 → wire 변환은
 *   아래 `when`/`val wire`가 유일한 지점이고, 새 분기는 컴파일 에러로 드러난다.
 * - **사용자가 쓴 문자열은 파라미터에 담지 않는다.** 제목·메모·덤프 원문 대신 길이·개수만 — 이 앱이
 *   다루는 것이 사용자의 머릿속 내용이다.
 * - **iOS와 공유하는 계약이다.** 같은 이름·같은 파라미터로 심어야 BigQuery에서 두 플랫폼이 합쳐진다.
 *
 * GA4 wire 규칙(값 3타입·이름 규격·개수 상한)의 집행은 `core:analytics`가 한다 — 호출부는 도메인 값을
 * 그대로 넘긴다. null 파라미터는 전송에서 빠지므로 "모름"의 표현이다(0과 구분된다).
 *
 * `elapsed_ms`는 **그 이벤트가 닫는 단위의 지속 시간**이다 — 턴 이벤트는 프롬프트가 뜬 순간부터
 * 사용자가 행동한 순간까지, 구간 이벤트(쪼개기·온보딩)는 그 구간의 시작 표식부터 끝까지.
 * 기계 시간(AI 왕복)은 `latency_ms`로 이름을 나눠 사람 시간과 섞이지 않게 한다.
 */

/** 쪼개기가 시작된 경위 — 세 진입로가 서로 다른 의도라 한 값으로 뭉치면 A 가설의 층이 흐려진다. */
internal enum class SplitTrigger(val wire: String) {
    /** 대상 선택 카드에서 골랐다. */
    Candidate("candidate"),

    /** 할 일 상세 시트의 [할 일 쪼개기] — 챗 밖에서 지목해 들어온 경우. */
    EditSheet("edit_sheet"),

    /** 쪼갤 일을 직접 적었다(write-first) — 그 순간 최상위 할 일도 하나 생긴다. */
    WriteFirst("write_first"),
}

/** 후보 카드가 뜬 맥락 — 진입 판정이 고른 "오늘의 남은 일"과 방금 저장한 것들은 다른 모집단이다. */
internal enum class CandidateTrigger(val wire: String) {
    EntryPolicy("entry_policy"),
    AfterSave("after_save"),
}

/** 할 일이 만들어진 경로. 값이 뭉치면 홈에서 직접 적은 것과 AI가 뽑아 준 것을 나중에 가를 수 없다. */
internal enum class TaskSource(val wire: String) {
    AiDump("ai_dump"),
    AiSplit("ai_split"),
    AiQuickAdd("ai_quick_add"),
    AiSuggest("ai_suggest"),

    /** write-first로 적은 쪼개기 대상 — 사용자가 쓴 제목이지만 챗에서 태어난 최상위 할 일이다. */
    SplitTarget("split_target"),
}

internal fun ChatMode.wireName(): String = when (this) {
    ChatMode.None -> "none"
    ChatMode.BrainDump -> "brain_dump"
    ChatMode.Split -> "split"
    ChatMode.QuickAdd -> "quick_add"
    ChatMode.WhatNow -> "what_now"
}

/** 커밋된 카드의 출처. [ChatMode.None]은 커밋 경로가 없다 — `when` 망라를 채우는 자리다. */
internal fun ChatMode.committedTaskSource(): TaskSource = when (this) {
    ChatMode.BrainDump, ChatMode.None -> TaskSource.AiDump
    ChatMode.Split -> TaskSource.AiSplit
    ChatMode.QuickAdd -> TaskSource.AiQuickAdd
    ChatMode.WhatNow -> TaskSource.AiSuggest
}

/**
 * 실패의 성격 — [ChatViewModel]이 고르는 사용자 문구와 **같은 분기**다(한쪽만 고치면 화면과 로그가
 * 다른 이야기를 한다). 원본 코드는 `http_code`가 따로 싣는다: 5xx 한 버킷 안에서 503(용량)과
 * 500(버그)은 다음 행동이 다르다.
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

/** [HttpResponseStatus.Unknown]의 -1은 코드가 아니라 "모델에 없음"이라 싣지 않는다. */
private fun HttpResponseStatus?.httpCodeOrNull(): Long? = this?.code?.takeIf { it > 0 }?.toLong()

// ---- 관문 -------------------------------------------------------------------------------------

internal fun AnalyticsHelper.logOnboardingChatEntered() = logEvent(EVENT_ONBOARDING_CHAT_ENTERED)

/** 온보딩 **완주**([ChatContract.Intent.GoHome]) — 진입 기록과 달리 여기까지 온 사람만 센다. */
internal fun AnalyticsHelper.logOnboardingCompleted(savedCount: Int, elapsedMs: Long?) = logEvent(
    type = EVENT_ONBOARDING_COMPLETED,
    params = mapOf(
        PARAM_SAVED_COUNT to savedCount,
        PARAM_ELAPSED_MS to elapsedMs,
    ),
)

// ---- 입력·AI ----------------------------------------------------------------------------------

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

// ---- 쪼개기 -----------------------------------------------------------------------------------

/**
 * 후보 노출 1회 = 이 이벤트 1건 + 후보 수만큼의 [logSplitCandidateImpression]. GA4에 배열 파라미터가
 * 없어 후보별 사실은 행을 나눠야 하고, 그러면 노출 **횟수**를 셀 이름이 따로 필요하다 — 두 이름을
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
 * 후보 하나가 화면에 있었다는 사실 — **고르지 않은 후보가 남기는 유일한 흔적**이다. 선택되지 않은
 * 할 일은 DB에 아무것도 남기지 않으므로 이 행이 없으면 A 가설의 대조군을 사후에 만들 수 없다.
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

/**
 * 시작한 쪼개기가 저장 없이 끝났다. [sawResult]가 "AI가 끝내 단계를 못 냈다"와 "단계를 봤지만 담지
 * 않았다"를 가른다 — 같은 이탈이어도 고칠 곳이 다르다.
 */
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

// ---- 할 일 ------------------------------------------------------------------------------------

/**
 * 할 일 한 건이 생겼다. [sizeAtCreation]은 만들어진 시점의 예상 시간 — 남은 시간은 렌더 때 계산되므로
 * 이 값만이 원본이다. 제목은 [titleLength]로만 남는다.
 */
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
private const val PARAM_LAST_QUESTION_INDEX = "last_question_index"
private const val PARAM_INPUT_TYPE = "input_type"
private const val PARAM_STAGE = "stage"
private const val PARAM_REGENERATED = "regenerated"

private const val INPUT_TYPE_OPTION = "option"
private const val INPUT_TYPE_FREEFORM = "freeform"
private const val STAGE_QUESTION = "question"
private const val STAGE_RESULT = "result"
