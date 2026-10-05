package com.untangle.feature.plan

import com.untangle.core.analytics.event.api.AnalyticsHelper

/**
 * 이름·키·wire 값은 todo·timer·widget의 같은 이벤트와 한 BigQuery 컬럼을 쓴다. 한쪽만 바꾸면
 * 컴파일과 테스트는 통과하고 데이터에서만 갈린다.
 */

private const val EVENT_TASK_CREATED = "task_created"
private const val EVENT_TASK_STATUS_CHANGED = "task_status_changed"
private const val PARAM_TASK_ID = "task_id"
private const val PARAM_IS_SAMPLE = "is_sample"
private const val PARAM_PARENT_ID = "parent_id"
private const val PARAM_ONBOARDING = "onboarding"
private const val PARAM_TITLE_LENGTH = "title_length"
private const val PARAM_MEMO_LENGTH = "memo_length"
private const val PARAM_IS_TODAY = "is_today"
private const val PARAM_HAS_START_TIME = "has_start_time"
private const val PARAM_FROM = "from"
private const val PARAM_TO = "to"
private const val PARAM_SIZE_AT_CREATION = "size_at_creation"
private const val PARAM_IS_SPLIT = "is_split"
private const val PARAM_SUBTASK_COUNT = "subtask_count"
private const val PARAM_COMPLETED_SUBTASKS = "completed_subtasks"
private const val PARAM_SOURCE = "source"

private const val STATUS_ACTIVE = "active"
private const val STATUS_DONE = "done"
private const val SOURCE_PLAN = "plan"

/** [sizeAtCreation]은 `tasks.estimated_minutes` 원본이다. 화면용 블록 길이를 싣지 않는다. */
internal fun AnalyticsHelper.logPlanTaskStatusChanged(
    taskId: String,
    isSample: Boolean,
    toDone: Boolean,
    sizeAtCreation: Int?,
    subtaskCount: Int,
    completedSubtasks: Int,
) = logEvent(
    type = EVENT_TASK_STATUS_CHANGED,
    params = mapOf(
        PARAM_TASK_ID to taskId,
        PARAM_IS_SAMPLE to isSample,
        PARAM_PARENT_ID to null,
        PARAM_FROM to if (toDone) STATUS_ACTIVE else STATUS_DONE,
        PARAM_TO to if (toDone) STATUS_DONE else STATUS_ACTIVE,
        PARAM_SIZE_AT_CREATION to sizeAtCreation,
        PARAM_IS_SPLIT to (subtaskCount > 0),
        PARAM_SUBTASK_COUNT to subtaskCount,
        PARAM_COMPLETED_SUBTASKS to completedSubtasks,
        PARAM_SOURCE to SOURCE_PLAN,
    ),
)

/** 제목 원문은 싣지 않는다 — [titleLength]만(프라이버시 + GA4 100자 제한). */
internal fun AnalyticsHelper.logPlanTaskCreated(
    taskId: String,
    sizeAtCreation: Int?,
    titleLength: Int,
    memoLength: Int,
    isToday: Boolean,
    hasStartTime: Boolean,
) = logEvent(
    type = EVENT_TASK_CREATED,
    params = mapOf(
        PARAM_TASK_ID to taskId,
        PARAM_IS_SAMPLE to false,
        PARAM_PARENT_ID to null,
        // 온보딩 챗이 없어 언제나 false다. First value·Engaged의 `onboarding = false` 필터가 읽는다.
        PARAM_ONBOARDING to false,
        PARAM_SOURCE to SOURCE_PLAN,
        PARAM_SIZE_AT_CREATION to sizeAtCreation,
        PARAM_TITLE_LENGTH to titleLength,
        PARAM_MEMO_LENGTH to memoLength,
        PARAM_IS_TODAY to isToday,
        PARAM_HAS_START_TIME to hasStartTime,
    ),
)
