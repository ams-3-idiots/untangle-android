package com.untangle.feature.todo

import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.feature.todo.api.TodoRequest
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
private const val EVENT_NOTIFICATION_PERMISSION_RESULT = "notification_permission_result"
private const val EVENT_WIDGET_OPENED = "widget_opened"
private const val EVENT_WIDGET_ADD_OPENED = "widget_add_opened"
private const val PROP_NOTIFICATION_PERMISSION = "notif_permission"
private const val PARAM_GRANTED = "granted"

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
private const val PARAM_VISIBLE_COUNT = "visible_count"
private const val PARAM_ACTIVE_COUNT = "active_count"
private const val PARAM_SUBTASK_VISIBLE_COUNT = "subtask_visible_count"
private const val PARAM_TARGET = "target"
private const val PARAM_REMAINING_COUNT = "remaining_count"
private const val PARAM_WIDGET_KIND = "widget_kind"
private const val PARAM_ADD_TARGET = "add_target"

private const val SOURCE_MANUAL = "manual"
private const val TARGET_HOME = "home"
private const val ADD_TARGET_INBOX = "inbox"
private const val SOURCE_STARTUP = "startup"
private const val PERMISSION_GRANTED = "granted"
private const val PERMISSION_DENIED = "denied"
private const val PERMISSION_NOT_APPLICABLE = "n_a"

internal fun AnalyticsHelper.logNotificationPermissionResult(granted: Boolean) = logEvent(
    EVENT_NOTIFICATION_PERMISSION_RESULT,
    mapOf(PARAM_GRANTED to granted, PARAM_SOURCE to SOURCE_STARTUP),
)

internal fun AnalyticsHelper.updateNotificationPermissionProperty(granted: Boolean?) = setUserProperty(
    PROP_NOTIFICATION_PERMISSION,
    when (granted) {
        true -> PERMISSION_GRANTED
        false -> PERMISSION_DENIED
        null -> PERMISSION_NOT_APPLICABLE
    },
)

// 계획 탭의 `logPlanEntry`와 같은 이름·파라미터·값을 쓴다 — 다르면 두 탭의 위젯 진입을 한 표로 모아 볼 수 없다.
internal fun AnalyticsHelper.logTodoEntry(request: TodoRequest) {
    val source = request.source ?: return
    when (request) {
        is TodoRequest.ShowHome -> logEvent(
            type = EVENT_WIDGET_OPENED,
            params = mapOf(
                PARAM_TARGET to TARGET_HOME,
                PARAM_REMAINING_COUNT to source.remainingCount,
                PARAM_WIDGET_KIND to source.kind.wire,
            ),
        )

        is TodoRequest.Add -> logEvent(
            type = EVENT_WIDGET_ADD_OPENED,
            params = mapOf(
                PARAM_REMAINING_COUNT to source.remainingCount,
                PARAM_WIDGET_KIND to source.kind.wire,
                PARAM_ADD_TARGET to ADD_TARGET_INBOX,
            ),
        )
    }
}

/**
 * 온보딩 챗이 없어 언제나 false다. 상수라도 싣는 이유는 First value·Engaged의
 * `onboarding = false` 필터에 필요하기 때문이다.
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
 * @param subtaskCount `null` = **모른다**(0 아님). 화면의 목록에서 못 찾은 행에 0을
 *   적으면 "쪼개지 않은 할 일"이라는 거짓이 남는다.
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
internal fun AnalyticsHelper.logTaskDetailViewed(taskId: String, isSample: Boolean, isSplit: Boolean?) = logEvent(
    type = EVENT_TASK_DETAIL_VIEWED,
    params = mapOf(
        PARAM_TASK_ID to taskId,
        PARAM_IS_SAMPLE to isSample,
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
