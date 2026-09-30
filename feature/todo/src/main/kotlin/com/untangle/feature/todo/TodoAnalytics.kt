package com.untangle.feature.todo

import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.feature.todo.domain.model.HomeViewMode
import com.untangle.feature.todo.domain.model.TaskStatus
import com.untangle.feature.todo.domain.model.Todo

/**
 * 이 슬라이스 이벤트 택소노미의 단일 출처. 이름·키·wire 값은 **BigQuery 컬럼 계약**이라
 * 호출부마다 리터럴을 적으면 한쪽만 바뀌어도 컴파일·테스트는 통과하고 데이터에서만 갈린다.
 */

private const val EVENT_TASK_CREATED = "task_created"
private const val EVENT_TASK_STATUS_CHANGED = "task_status_changed"
private const val EVENT_TASK_LIST_VIEWED = "task_list_viewed"
private const val EVENT_TASK_DETAIL_VIEWED = "task_detail_viewed"
private const val EVENT_TASK_EDITED = "task_edited"
private const val EVENT_TODO_EDIT_OPENED = "todo_edit_opened"
private const val EVENT_FEEDBACK_SENT = "feedback_sent"
private const val EVENT_NOW_CARD_SWAPPED = "now_card_swapped"
private const val EVENT_NEXT_PICKED = "next_picked"
private const val EVENT_HOME_VIEW_CHANGED = "home_view_changed"
private const val EVENT_NOW_CARD_RENEGOTIATED = "now_card_renegotiated"

private const val PARAM_TASK_ID = "task_id"
private const val PARAM_IS_SAMPLE = "is_sample"
private const val PARAM_PARENT_ID = "parent_id"
private const val PARAM_ONBOARDING = "onboarding"
private const val PARAM_SOURCE = "source"
private const val PARAM_SIZE_AT_CREATION = "size_at_creation"
private const val PARAM_TITLE_LENGTH = "title_length"
private const val PARAM_MEMO_LENGTH = "memo_length"
private const val PARAM_FIELDS = "fields"
private const val PARAM_ELAPSED_MS = "elapsed_ms"
private const val PARAM_FROM = "from"
private const val PARAM_TO = "to"
private const val PARAM_IS_SPLIT = "is_split"
private const val PARAM_SUBTASK_COUNT = "subtask_count"
private const val PARAM_COMPLETED_SUBTASKS = "completed_subtasks"
private const val PARAM_RESET_DATE = "reset_date"
private const val PARAM_VISIBLE_COUNT = "visible_count"
private const val PARAM_ACTIVE_COUNT = "active_count"
private const val PARAM_SUBTASK_VISIBLE_COUNT = "subtask_visible_count"
private const val PARAM_KIND = "kind"
private const val PARAM_VIEW = "view"
private const val PARAM_SENT_BACK_COUNT = "sent_back_count"
private const val PARAM_CHOICE = "choice"

private const val SOURCE_MANUAL = "manual"

/**
 * 완료의 출처. 타이머(`timer`)·위젯(`widget`)은 각자 모듈에서 같은 키에 자기 값을 싣는다 — 여기는 이
 * 피처가 보내는 값만 있다. 목록 뷰의 체크는 출처를 싣지 않는다(한 완료가 두 값으로 나가면 코호트가
 * 겹친다).
 */
internal enum class TaskStatusSource { CARD, ARCHIVE_RESTORE }

/** 고른 행이 세트였는지 단독이었는지. 단독은 부모 id 를 싣지 않는다. */
internal enum class PickedKind { SET, SINGLE }

/** 재협상 시트의 답. 시트가 열렸다는 사실은 따로 찍지 않는다 — 답 이벤트가 열림을 함께 뜻한다. */
internal enum class RenegotiationAnswer { SPLIT, KEEP, DISMISSED }

/**
 * 홈·상세 시트는 강제 온보딩 구간이 끝난 뒤에만 닿아 언제나 false다. 상수라도 싣는 이유는
 * First value·Engaged의 `onboarding = false` 필터에 필요하기 때문이다. 활성화에는 온보딩 계획도 포함한다.
 */
private const val TODO_ONBOARDING = false

/** 제목 원문은 싣지 않는다 — [titleLength]만(프라이버시 + GA4 100자 제한). */
internal fun AnalyticsHelper.logTaskCreated(
    taskId: String,
    parentId: String?,
    isSample: Boolean,
    sizeAtCreation: Int?,
    titleLength: Int,
    memoLength: Int,
) = logEvent(
    type = EVENT_TASK_CREATED,
    params = mapOf(
        PARAM_TASK_ID to taskId,
        PARAM_IS_SAMPLE to isSample,
        PARAM_PARENT_ID to parentId,
        PARAM_ONBOARDING to TODO_ONBOARDING,
        PARAM_SOURCE to SOURCE_MANUAL,
        PARAM_SIZE_AT_CREATION to sizeAtCreation,
        PARAM_TITLE_LENGTH to titleLength,
        PARAM_MEMO_LENGTH to memoLength,
    ),
)

internal fun AnalyticsHelper.logTodoEditOpened(taskId: String, isSample: Boolean, isSplit: Boolean) = logEvent(
    type = EVENT_TODO_EDIT_OPENED,
    params = mapOf(PARAM_TASK_ID to taskId, PARAM_IS_SAMPLE to isSample, PARAM_IS_SPLIT to isSplit),
)

internal fun AnalyticsHelper.logTaskEdited(origin: Todo, saved: Todo, elapsedMs: Long) {
    val previousSubtasks = origin.subtasks.associateBy { it.id }
    val savedIds = saved.subtasks.mapTo(mutableSetOf()) { it.id }
    val existing = saved.subtasks.mapNotNull { row -> previousSubtasks[row.id]?.let { it to row } }
    // 순서와 어휘는 wire 계약이다. 전부 바뀌어도 GA4 문자열 상한 100자를 넘지 않는다.
    val fields = buildList {
        if (origin.title != saved.title) add("title")
        if (origin.memo.orEmpty().trim() != saved.memo.orEmpty().trim()) add("memo")
        if (origin.estimatedMinutes != saved.estimatedMinutes) add("estimate")
        if (origin.status != saved.status) add("status")
        if (origin.remindAt != saved.remindAt) add("remind_at")
        if (existing.any { (before, after) -> before.title != after.title }) add("subtask_title")
        if (previousSubtasks.keys.any { it !in savedIds }) add("subtask_deleted")
        if (saved.subtasks.any { it.id !in previousSubtasks }) add("subtask_added")
        if (existing.any { (before, after) -> before.isDone != after.isDone }) add("subtask_status")
    }
    if (fields.isEmpty()) return
    logEvent(
        type = EVENT_TASK_EDITED,
        params = mapOf(
            PARAM_TASK_ID to origin.id,
            PARAM_IS_SAMPLE to origin.isSample,
            PARAM_FIELDS to fields.joinToString(","),
            // 마지막 하위 행을 지운 편집도 쪼갠 할 일의 수정으로 남긴다.
            PARAM_IS_SPLIT to origin.subtasks.isNotEmpty(),
            PARAM_MEMO_LENGTH to saved.memo.orEmpty().length,
            PARAM_ELAPSED_MS to elapsedMs,
        ),
    )
}

internal fun AnalyticsHelper.logHomeFeedbackSent(textLength: Int) = logEvent(
    type = EVENT_FEEDBACK_SENT,
    params = mapOf(
        PARAM_SOURCE to "home_prompt",
        "type" to "other",
        "text_length" to textLength,
    ),
)

/**
 * 파라미터는 **언제나 이벤트 주체 그 행**을 설명한다 — 하위 행이면 자기 자식 수(0)이지 부모의
 * 수가 아니다. 부모 맥락은 [parentId] 조인으로 붙인다.
 *
 * @param sizeAtCreation `tasks.estimated_minutes` 원본 — 하위 완료로 줄어드는 "남은 시간"이 아니다.
 *   진행에 따라 변하는 값을 크기로 쓰면 "작은 할 일이 완료된다"는 역인과가 데이터에 박힌다.
 * @param subtaskCount `null` = **모른다**(0 아님). 하위를 붙이지 않는 스트림(보관함)의 행에 0을
 *   적으면 "쪼개지 않은 할 일"이라는 거짓이 남는다.
 * @param resetDate 하루 리셋으로 인한 전이일 때의 논리 날짜 — 사용자가 직접 보관한 것과
 *   미뤄져서 보관된 것을 가르는 유일한 표식.
 */
internal fun AnalyticsHelper.logTaskStatusChanged(
    taskId: String,
    parentId: String?,
    isSample: Boolean,
    from: TaskStatus,
    to: TaskStatus,
    sizeAtCreation: Int?,
    subtaskCount: Int?,
    completedSubtasks: Int?,
    resetDate: String? = null,
    source: TaskStatusSource? = null,
) = logEvent(
    type = EVENT_TASK_STATUS_CHANGED,
    params = mapOf(
        PARAM_TASK_ID to taskId,
        PARAM_IS_SAMPLE to isSample,
        PARAM_PARENT_ID to parentId,
        PARAM_FROM to from.toAnalyticsValue(),
        PARAM_TO to to.toAnalyticsValue(),
        PARAM_SIZE_AT_CREATION to sizeAtCreation,
        PARAM_IS_SPLIT to subtaskCount?.let { it > 0 },
        PARAM_SUBTASK_COUNT to subtaskCount,
        PARAM_COMPLETED_SUBTASKS to completedSubtasks,
        PARAM_RESET_DATE to resetDate,
        PARAM_SOURCE to source?.toAnalyticsValue(),
    ),
)

/**
 * 셋 다 **로딩이 끝난 첫 상태**의 값이어야 한다 — 진입 즉시 찍으면 0이 기록돼
 * "목록을 봤는데 아무것도 안 했다"가 조용히 오염된다.
 *
 * @param view 첫 상태가 그려진 뷰 모드. `null` = 오늘 0개라 두 뷰 어느 쪽도 그려지지 않았다 —
 *   빈 본문은 뷰 모드와 무관한 한 벌이라 여기에 `card`/`list` 를 실으면 보지 않은 화면이 기록된다.
 *   그 뒤 토글로 바꾼 것은 [logHomeViewChanged] 가 담는다.
 */
internal fun AnalyticsHelper.logTaskListViewed(
    visibleCount: Int,
    activeCount: Int,
    subtaskVisibleCount: Int,
    view: HomeViewMode?,
) = logEvent(
    type = EVENT_TASK_LIST_VIEWED,
    params = mapOf(
        PARAM_VISIBLE_COUNT to visibleCount,
        PARAM_ACTIVE_COUNT to activeCount,
        PARAM_SUBTASK_VISIBLE_COUNT to subtaskVisibleCount,
        PARAM_VIEW to view?.toAnalyticsValue(),
    ),
)

/** [isSplit] `null` = 대상을 홈 스냅샷에서 찾지 못함(모름). */
internal fun AnalyticsHelper.logTaskDetailViewed(taskId: String, isSample: Boolean, isSplit: Boolean?) = logEvent(
    type = EVENT_TASK_DETAIL_VIEWED,
    params = mapOf(
        PARAM_TASK_ID to taskId,
        PARAM_IS_SAMPLE to isSample,
        PARAM_IS_SPLIT to isSplit,
    ),
)

/**
 * 뒷 카드 탭. [taskId] 는 **뒤로 보내진 행동**(탭 직전의 지금)이다 — 올라온 행동을 실으면 회피의
 * 대상이 바뀐다. [parentId] 는 그 행동이 하위 작업일 때의 부모이고 부모 자신이면 null 이다.
 *
 * @param sentBackCount 그 탭 뒤 그 행동의 그날 누적 횟수. 세 번째 탭이면 3 이다.
 */
internal fun AnalyticsHelper.logNowCardSwapped(
    taskId: String,
    parentId: String?,
    isSample: Boolean,
    sentBackCount: Int,
) = logEvent(
    type = EVENT_NOW_CARD_SWAPPED,
    params = mapOf(
        PARAM_TASK_ID to taskId,
        PARAM_IS_SAMPLE to isSample,
        PARAM_PARENT_ID to parentId,
        PARAM_SENT_BACK_COUNT to sentBackCount,
    ),
)

/** [taskId] 는 뒤로 보내진 행동, [parentId] 는 그 부모다 — [logNowCardSwapped] 와 같은 주체다. */
internal fun AnalyticsHelper.logNowCardRenegotiated(
    taskId: String,
    parentId: String?,
    isSample: Boolean,
    answer: RenegotiationAnswer,
) = logEvent(
    type = EVENT_NOW_CARD_RENEGOTIATED,
    params = mapOf(
        PARAM_TASK_ID to taskId,
        PARAM_IS_SAMPLE to isSample,
        PARAM_PARENT_ID to parentId,
        PARAM_CHOICE to answer.toAnalyticsValue(),
    ),
)

/**
 * 시트의 '다음으로'. [parentId] 는 [PickedKind.SET] 일 때만 싣는다 — 단독 행동에 자기 id 를 부모로
 * 실으면 세트로 읽힌다.
 */
internal fun AnalyticsHelper.logNextPicked(
    taskId: String,
    parentId: String?,
    isSample: Boolean,
    kind: PickedKind,
) = logEvent(
    type = EVENT_NEXT_PICKED,
    params = mapOf(
        PARAM_TASK_ID to taskId,
        PARAM_IS_SAMPLE to isSample,
        PARAM_PARENT_ID to parentId.takeIf { kind == PickedKind.SET },
        PARAM_KIND to kind.toAnalyticsValue(),
    ),
)

/**
 * 헤더 토글. 뷰 모드를 바꾸는 자리가 토글 하나라 출처 값이 없다. **저장된 값으로 시작할 때는 부르지
 * 않는다** — 시작을 찍으면 매 진입이 전환으로 세어진다.
 */
internal fun AnalyticsHelper.logHomeViewChanged(to: HomeViewMode) = logEvent(
    type = EVENT_HOME_VIEW_CHANGED,
    params = mapOf(PARAM_TO to to.toAnalyticsValue()),
)

/**
 * `data/mapper`의 `toCode()`와 값이 같지만 **일부러 따로 쓴다** — 저장 코드를 바꾸는 리팩터가
 * 택소노미를 조용히 재정의하면 안 된다. 두 `when`은 서로 독립이다.
 */
private fun TaskStatus.toAnalyticsValue(): String = when (this) {
    TaskStatus.ACTIVE -> "active"
    TaskStatus.DONE -> "done"
    TaskStatus.ARCHIVED -> "archived"
}

/** `HomeCardStateMapper.toCode()` 와 값이 같지만 같은 이유로 따로 쓴다. */
private fun HomeViewMode.toAnalyticsValue(): String = when (this) {
    HomeViewMode.CARD -> "card"
    HomeViewMode.LIST -> "list"
}

private fun TaskStatusSource.toAnalyticsValue(): String = when (this) {
    TaskStatusSource.CARD -> "card"
    TaskStatusSource.ARCHIVE_RESTORE -> "archive_restore"
}

private fun PickedKind.toAnalyticsValue(): String = when (this) {
    PickedKind.SET -> "set"
    PickedKind.SINGLE -> "single"
}

private fun RenegotiationAnswer.toAnalyticsValue(): String = when (this) {
    RenegotiationAnswer.SPLIT -> "split"
    RenegotiationAnswer.KEEP -> "keep"
    RenegotiationAnswer.DISMISSED -> "dismissed"
}

internal fun AnalyticsHelper.logReminderChanged(
    taskId: String,
    isSample: Boolean,
    before: java.time.Instant?,
    after: java.time.Instant?,
) {
    if (before == after) return
    val event = when {
        after == null -> "reminder_cancelled"
        before == null -> "reminder_set"
        else -> "reminder_updated"
    }
    logEvent(event, mapOf(
        "task_id" to taskId,
        PARAM_IS_SAMPLE to isSample,
        "reservation_id" to after?.let { "$taskId:${it.toEpochMilli()}" },
        "previous_reservation_id" to before?.let { "$taskId:${it.toEpochMilli()}" },
        "scheduled_at_ms" to after?.toEpochMilli(),
        "previous_scheduled_at_ms" to before?.toEpochMilli(),
    ))
}
