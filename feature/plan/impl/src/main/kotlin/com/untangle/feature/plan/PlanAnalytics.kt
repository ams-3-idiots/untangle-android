package com.untangle.feature.plan

import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.deeplink.Source
import com.untangle.feature.plan.api.PlanRequest
import com.untangle.feature.plan.domain.model.PlanTaskDetail
import com.untangle.feature.plan.domain.model.PlanViewMode
import java.time.Instant

/**
 * 이름·키·wire 값은 todo·timer·widget의 같은 이벤트와 한 BigQuery 컬럼을 쓴다. 한쪽만 바꾸면
 * 컴파일과 테스트는 통과하고 데이터에서만 갈린다.
 */

private const val EVENT_TASK_CREATED = "task_created"
private const val EVENT_TASK_STATUS_CHANGED = "task_status_changed"
private const val EVENT_TASK_DETAIL_VIEWED = "task_detail_viewed"
private const val EVENT_TASK_EDITED = "task_edited"
private const val EVENT_TODO_EDIT_OPENED = "todo_edit_opened"
private const val EVENT_WIDGET_OPENED = "widget_opened"
private const val EVENT_WIDGET_ADD_OPENED = "widget_add_opened"
private const val EVENT_REMINDER_OPENED = "reminder_opened"
private const val EVENT_PUSH_OPENED = "push_opened"
private const val EVENT_PLAN_VIEW_CHANGED = "plan_view_changed"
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
private const val PARAM_FIELDS = "fields"
private const val PARAM_ELAPSED_MS = "elapsed_ms"
private const val PARAM_TARGET = "target"
private const val PARAM_REMAINING_COUNT = "remaining_count"
private const val PARAM_WIDGET_KIND = "widget_kind"
private const val PARAM_ADD_TARGET = "add_target"
private const val PARAM_RESERVATION_ID = "reservation_id"
private const val PARAM_CAMPAIGN_TYPE = "campaign_type"
private const val PARAM_NOTIFICATION_ID = "notification_id"

private const val STATUS_ACTIVE = "active"
private const val STATUS_DONE = "done"
private const val SOURCE_PLAN = "plan"
private const val SOURCE_MANUAL = "manual"
private const val TARGET_TASK = "task"
private const val TARGET_HOME = "home"
private const val ADD_TARGET_TODAY = "today"
private const val VIEW_LIST = "list"
private const val VIEW_CALENDAR = "calendar"

/** 온보딩 챗이 없어 언제나 false다. todo의 `task_created`와 같은 필터 컬럼을 채운다. */
private const val PLAN_ONBOARDING = false

/**
 * [sizeAtCreation]은 `tasks.estimated_minutes` 원본이다. 화면용 블록 길이를 싣지 않는다.
 * [parentId]는 하위 할 일 체크(시트·목록 카드)일 때만 채우고, 그 행의 [subtaskCount]·[completedSubtasks]는 0이다.
 */
internal fun AnalyticsHelper.logPlanTaskStatusChanged(
    taskId: String,
    isSample: Boolean,
    toDone: Boolean,
    sizeAtCreation: Int?,
    subtaskCount: Int,
    completedSubtasks: Int,
    parentId: String? = null,
) = logEvent(
    type = EVENT_TASK_STATUS_CHANGED,
    params = mapOf(
        PARAM_TASK_ID to taskId,
        PARAM_IS_SAMPLE to isSample,
        PARAM_PARENT_ID to parentId,
        PARAM_FROM to if (toDone) STATUS_ACTIVE else STATUS_DONE,
        PARAM_TO to if (toDone) STATUS_DONE else STATUS_ACTIVE,
        PARAM_SIZE_AT_CREATION to sizeAtCreation,
        PARAM_IS_SPLIT to (subtaskCount > 0),
        PARAM_SUBTASK_COUNT to subtaskCount,
        PARAM_COMPLETED_SUBTASKS to completedSubtasks,
        PARAM_SOURCE to SOURCE_PLAN,
    ),
)

internal fun AnalyticsHelper.logPlanEntry(request: PlanRequest) {
    val source = request.source
    when (request) {
        // `task_id`는 `target`이 task일 때만 싣는다 — 머리·여백 진입에 id를 실으면 그 할 일을 열어 본 것으로 읽힌다.
        is PlanRequest.ShowToday -> when (source) {
            is Source.Widget -> logEvent(
                type = EVENT_WIDGET_OPENED,
                params = mapOf(
                    PARAM_TARGET to TARGET_HOME,
                    PARAM_REMAINING_COUNT to source.remainingCount,
                    PARAM_WIDGET_KIND to source.kind,
                ),
            )

            is Source.Push -> logPushOpened(source)
            is Source.Reminder, null -> Unit
        }

        is PlanRequest.AddToday -> when (source) {
            is Source.Widget -> logEvent(
                type = EVENT_WIDGET_ADD_OPENED,
                params = mapOf(
                    PARAM_REMAINING_COUNT to source.remainingCount,
                    PARAM_WIDGET_KIND to source.kind,
                    PARAM_ADD_TARGET to ADD_TARGET_TODAY,
                ),
            )

            is Source.Push -> logPushOpened(source)
            is Source.Reminder, null -> Unit
        }

        is PlanRequest.OpenTask -> when (source) {
            is Source.Widget -> logEvent(
                type = EVENT_WIDGET_OPENED,
                params = mapOf(
                    PARAM_TARGET to TARGET_TASK,
                    PARAM_TASK_ID to request.taskId,
                    PARAM_IS_SAMPLE to request.isSample,
                    PARAM_REMAINING_COUNT to source.remainingCount,
                    PARAM_WIDGET_KIND to source.kind,
                ),
            )

            is Source.Reminder -> logEvent(
                type = EVENT_REMINDER_OPENED,
                params = mapOf(
                    PARAM_TASK_ID to request.taskId,
                    PARAM_IS_SAMPLE to request.isSample,
                    PARAM_RESERVATION_ID to source.reservationId,
                ),
            )

            is Source.Push, null -> Unit
        }

        is PlanRequest.ShowDay -> Unit
    }
}

private fun AnalyticsHelper.logPushOpened(source: Source.Push) = logEvent(
    type = EVENT_PUSH_OPENED,
    params = mapOf(
        PARAM_CAMPAIGN_TYPE to source.campaignType,
        PARAM_NOTIFICATION_ID to source.notificationId,
    ),
)

internal fun AnalyticsHelper.logPlanTaskDetailViewed(taskId: String, isSample: Boolean, isSplit: Boolean) = logEvent(
    type = EVENT_TASK_DETAIL_VIEWED,
    params = mapOf(
        PARAM_TASK_ID to taskId,
        PARAM_IS_SAMPLE to isSample,
        PARAM_IS_SPLIT to isSplit,
        PARAM_SOURCE to SOURCE_PLAN,
    ),
)

internal fun AnalyticsHelper.logPlanTodoEditOpened(taskId: String, isSample: Boolean, isSplit: Boolean) = logEvent(
    type = EVENT_TODO_EDIT_OPENED,
    params = mapOf(
        PARAM_TASK_ID to taskId,
        PARAM_IS_SAMPLE to isSample,
        PARAM_IS_SPLIT to isSplit,
        PARAM_SOURCE to SOURCE_PLAN,
    ),
)

/** 제목·메모 원문은 싣지 않는다 — 길이만(프라이버시). */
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
        PARAM_ONBOARDING to PLAN_ONBOARDING,
        PARAM_SOURCE to SOURCE_PLAN,
        PARAM_SIZE_AT_CREATION to sizeAtCreation,
        PARAM_TITLE_LENGTH to titleLength,
        PARAM_MEMO_LENGTH to memoLength,
        PARAM_IS_TODAY to isToday,
        PARAM_HAS_START_TIME to hasStartTime,
    ),
)

/** `source`는 화면 출처가 아니라 생성 방식이라 todo와 같은 `manual`이다. */
internal fun AnalyticsHelper.logPlanSubtaskCreated(
    taskId: String,
    parentId: String,
    isSample: Boolean,
    sizeAtCreation: Int?,
    titleLength: Int,
) = logEvent(
    type = EVENT_TASK_CREATED,
    params = mapOf(
        PARAM_TASK_ID to taskId,
        PARAM_IS_SAMPLE to isSample,
        PARAM_PARENT_ID to parentId,
        PARAM_ONBOARDING to PLAN_ONBOARDING,
        PARAM_SOURCE to SOURCE_MANUAL,
        PARAM_SIZE_AT_CREATION to sizeAtCreation,
        PARAM_TITLE_LENGTH to titleLength,
        PARAM_MEMO_LENGTH to 0,
    ),
)

internal fun AnalyticsHelper.logPlanTaskEdited(origin: PlanTaskDetail, saved: PlanTaskDetail, elapsedMs: Long) {
    val previousSubtasks = origin.subtasks.associateBy { it.id }
    val savedIds = saved.subtasks.mapTo(mutableSetOf()) { it.id }
    val existing = saved.subtasks.mapNotNull { row -> previousSubtasks[row.id]?.let { it to row } }
    // 순서와 어휘는 todo의 `task_edited`와 같은 wire 계약이다. 전부 바뀌어도 GA4 문자열 상한 100자를 넘지 않는다.
    val fields = buildList {
        if (origin.title != saved.title) add("title")
        if (origin.memo.orEmpty().trim() != saved.memo.orEmpty().trim()) add("memo")
        if (origin.estimatedMinutes != saved.estimatedMinutes) add("estimate")
        if (origin.isDone != saved.isDone) add("status")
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
            PARAM_SOURCE to SOURCE_PLAN,
        ),
    )
}

/** 알림 이벤트는 출처를 싣지 않는다 — todo의 같은 이벤트와 한 코호트다. */
internal fun AnalyticsHelper.logPlanReminderChanged(
    taskId: String,
    isSample: Boolean,
    before: Instant?,
    after: Instant?,
) {
    if (before == after) return
    val event = when {
        after == null -> "reminder_cancelled"
        before == null -> "reminder_set"
        else -> "reminder_updated"
    }
    logEvent(
        event,
        mapOf(
            PARAM_TASK_ID to taskId,
            PARAM_IS_SAMPLE to isSample,
            "reservation_id" to after?.let { "$taskId:${it.toEpochMilli()}" },
            "previous_reservation_id" to before?.let { "$taskId:${it.toEpochMilli()}" },
            "scheduled_at_ms" to after?.toEpochMilli(),
            "previous_scheduled_at_ms" to before?.toEpochMilli(),
        ),
    )
}

internal fun AnalyticsHelper.logPlanViewChanged(to: PlanViewMode) {
    logEvent(
        EVENT_PLAN_VIEW_CHANGED,
        mapOf(
            PARAM_TO to when (to) {
                PlanViewMode.LIST -> VIEW_LIST
                PlanViewMode.CALENDAR -> VIEW_CALENDAR
            },
        ),
    )
}
