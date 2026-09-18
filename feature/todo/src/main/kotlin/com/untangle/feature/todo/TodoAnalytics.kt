package com.untangle.feature.todo

import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.feature.todo.domain.model.TaskStatus

/**
 * 이 슬라이스 이벤트 택소노미의 단일 출처. 이름·키·wire 값은 **BigQuery 컬럼 계약**이라
 * 호출부마다 리터럴을 적으면 한쪽만 바뀌어도 컴파일·테스트는 통과하고 데이터에서만 갈린다.
 */

private const val EVENT_TASK_CREATED = "task_created"
private const val EVENT_TASK_STATUS_CHANGED = "task_status_changed"
private const val EVENT_TASK_LIST_VIEWED = "task_list_viewed"
private const val EVENT_TASK_DETAIL_VIEWED = "task_detail_viewed"

private const val PARAM_TASK_ID = "task_id"
private const val PARAM_PARENT_ID = "parent_id"
private const val PARAM_ONBOARDING = "onboarding"
private const val PARAM_SOURCE = "source"
private const val PARAM_SIZE_AT_CREATION = "size_at_creation"
private const val PARAM_TITLE_LENGTH = "title_length"
private const val PARAM_FROM = "from"
private const val PARAM_TO = "to"
private const val PARAM_IS_SPLIT = "is_split"
private const val PARAM_SUBTASK_COUNT = "subtask_count"
private const val PARAM_COMPLETED_SUBTASKS = "completed_subtasks"
private const val PARAM_RESET_DATE = "reset_date"
private const val PARAM_VISIBLE_COUNT = "visible_count"
private const val PARAM_ACTIVE_COUNT = "active_count"
private const val PARAM_SUBTASK_VISIBLE_COUNT = "subtask_visible_count"

private const val SOURCE_MANUAL = "manual"

/**
 * 홈·상세 시트는 강제 온보딩 구간이 끝난 뒤에만 닿아 언제나 false다. 상수라도 싣는 이유는
 * 활성화 분자가 `onboarding = false`로 걸러지기 때문 — 컬럼이 비면 그 필터가 이벤트를 통째로 떨어뜨린다.
 */
private const val TODO_ONBOARDING = false

/** 제목 원문은 싣지 않는다 — [titleLength]만(프라이버시 + GA4 100자 제한). */
internal fun AnalyticsHelper.logTaskCreated(
    taskId: String,
    sizeAtCreation: Int?,
    titleLength: Int,
) = logEvent(
    type = EVENT_TASK_CREATED,
    params = mapOf(
        PARAM_TASK_ID to taskId,
        PARAM_ONBOARDING to TODO_ONBOARDING,
        PARAM_SOURCE to SOURCE_MANUAL,
        PARAM_SIZE_AT_CREATION to sizeAtCreation,
        PARAM_TITLE_LENGTH to titleLength,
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
    from: TaskStatus,
    to: TaskStatus,
    sizeAtCreation: Int?,
    subtaskCount: Int?,
    completedSubtasks: Int?,
    resetDate: String? = null,
) = logEvent(
    type = EVENT_TASK_STATUS_CHANGED,
    params = mapOf(
        PARAM_TASK_ID to taskId,
        PARAM_PARENT_ID to parentId,
        PARAM_FROM to from.toAnalyticsValue(),
        PARAM_TO to to.toAnalyticsValue(),
        PARAM_SIZE_AT_CREATION to sizeAtCreation,
        PARAM_IS_SPLIT to subtaskCount?.let { it > 0 },
        PARAM_SUBTASK_COUNT to subtaskCount,
        PARAM_COMPLETED_SUBTASKS to completedSubtasks,
        PARAM_RESET_DATE to resetDate,
    ),
)

/**
 * 셋 다 **로딩이 끝난 첫 상태**의 값이어야 한다 — 진입 즉시 찍으면 0이 기록돼
 * "목록을 봤는데 아무것도 안 했다"가 조용히 오염된다.
 */
internal fun AnalyticsHelper.logTaskListViewed(
    visibleCount: Int,
    activeCount: Int,
    subtaskVisibleCount: Int,
) = logEvent(
    type = EVENT_TASK_LIST_VIEWED,
    params = mapOf(
        PARAM_VISIBLE_COUNT to visibleCount,
        PARAM_ACTIVE_COUNT to activeCount,
        PARAM_SUBTASK_VISIBLE_COUNT to subtaskVisibleCount,
    ),
)

/** [isSplit] `null` = 대상을 홈 스냅샷에서 찾지 못함(모름). */
internal fun AnalyticsHelper.logTaskDetailViewed(taskId: String, isSplit: Boolean?) = logEvent(
    type = EVENT_TASK_DETAIL_VIEWED,
    params = mapOf(
        PARAM_TASK_ID to taskId,
        PARAM_IS_SPLIT to isSplit,
    ),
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

internal fun AnalyticsHelper.logReminderChanged(taskId: String, before: java.time.Instant?, after: java.time.Instant?) {
    if (before == after) return
    val event = when {
        after == null -> "reminder_cancelled"
        before == null -> "reminder_set"
        else -> "reminder_updated"
    }
    logEvent(event, mapOf(
        "task_id" to taskId,
        "reservation_id" to after?.let { "$taskId:${it.toEpochMilli()}" },
        "previous_reservation_id" to before?.let { "$taskId:${it.toEpochMilli()}" },
        "scheduled_at_ms" to after?.toEpochMilli(),
        "previous_scheduled_at_ms" to before?.toEpochMilli(),
    ))
}
