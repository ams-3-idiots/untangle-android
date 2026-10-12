package com.untangle.feature.widget

import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.feature.widget.domain.model.STATUS_ACTIVE
import com.untangle.feature.widget.domain.model.STATUS_DONE

/**
 * 이 모듈 이벤트 택소노미의 단일 출처. 이름·키·wire 값은 **BigQuery 컬럼 계약**이라 호출부마다
 * 리터럴을 적으면 한쪽만 바뀌어도 컴파일·테스트는 통과하고 데이터에서만 갈린다.
 *
 * **위젯 갱신은 계측하지 않는다** — 갱신 횟수는 사용자의 행동이 아니라 데이터가 바뀐 횟수다.
 * 노출도 세지 않는다: 이번 설계가 데이터가 바뀔 때마다 갱신하므로 갱신 횟수는 사용자가 위젯을 본
 * 횟수가 아니라 그날 할 일을 얼마나 고쳤는지를 재고, 주기 갱신이 거기에 하루 마흔여덟 번을 얹는다.
 */

private const val EVENT_WIDGET_PLACED = "widget_placed"
private const val EVENT_WIDGET_REMOVED = "widget_removed"
private const val EVENT_WIDGET_OPENED = "widget_opened"
private const val EVENT_WIDGET_ADD_OPENED = "widget_add_opened"

/**
 * `:feature:todo` 의 것과 **이름도 키도 같다** — 두 모듈이 같은 분석 컬럼에 쓴다. 한쪽을 고치면
 * 다른 쪽도 함께 고친다.
 */
private const val EVENT_TASK_STATUS_CHANGED = "task_status_changed"

/**
 * 이벤트 파라미터와 사용자 속성에 **같은 이름**으로 실린다 — 파라미터는 그 순간의 개수이고
 * 속성은 지금의 개수다.
 */
internal const val WIDGET_COUNT = "widget_count"

private const val PARAM_REMAINING_COUNT = "remaining_count"
private const val PARAM_TARGET = "target"
private const val PARAM_TASK_ID = "task_id"
private const val PARAM_IS_SAMPLE = "is_sample"
private const val PARAM_PARENT_ID = "parent_id"
private const val PARAM_FROM = "from"
private const val PARAM_TO = "to"
private const val PARAM_SOURCE = "source"
private const val PARAM_SIZE_AT_CREATION = "size_at_creation"
private const val PARAM_IS_SPLIT = "is_split"
private const val PARAM_SUBTASK_COUNT = "subtask_count"
private const val PARAM_COMPLETED_SUBTASKS = "completed_subtasks"

private const val TARGET_TASK = "task"
private const val TARGET_HOME = "home"
private const val SOURCE_WIDGET = "widget"

/** 고유값이 많은 값을 맞춤 측정기준으로 올리지 않는다는 기존 방침을 따라 세 값으로 접는다. */
internal fun widgetCountBucket(count: Int): String = when {
    count <= 0 -> "0"
    count == 1 -> "1"
    else -> "2+"
}

internal fun AnalyticsHelper.setWidgetCount(count: Int) =
    setUserProperty(WIDGET_COUNT, widgetCountBucket(count))

internal fun AnalyticsHelper.logWidgetPlaced(count: Int) =
    logEvent(EVENT_WIDGET_PLACED, mapOf(WIDGET_COUNT to count))

internal fun AnalyticsHelper.logWidgetRemoved(count: Int) =
    logEvent(EVENT_WIDGET_REMOVED, mapOf(WIDGET_COUNT to count))

/**
 * 위젯 진입은 `app` 이 인텐트를 받는 자리에서만 알 수 있어 이 함수만 공개다.
 *
 * 행 탭과 그 밖의 자리를 이벤트 둘로 가르지 않는 것은 두 진입이 같은 질문의 분자를 이루기 때문이다
 * — 나누어 두면 볼 때마다 두 이벤트를 더해야 한다. 반대로 `+` 는 **별개 이벤트**다: 진입과 생성을
 * 한 이벤트로 합치면 `+` 를 누르고도 아무것도 적지 않고 닫은 경우가 사라지는데, 그 이탈이야말로
 * 위젯의 `+` 가 쓸모 있는지를 가르는 값이다.
 */
fun AnalyticsHelper.logWidgetEntry(entry: WidgetEntry) = when (entry) {
    is WidgetEntry.AddTodo -> logEvent(
        EVENT_WIDGET_ADD_OPENED,
        mapOf(PARAM_REMAINING_COUNT to entry.remainingCount),
    )

    is WidgetEntry.OpenTodo -> logEvent(
        EVENT_WIDGET_OPENED,
        mapOf(
            PARAM_TARGET to TARGET_TASK,
            PARAM_TASK_ID to entry.taskId,
            PARAM_IS_SAMPLE to entry.isSample,
            PARAM_REMAINING_COUNT to entry.remainingCount,
        ),
    )

    // `task_id` 는 `target` 이 task 일 때만 싣는다 — 머리·빈 상태·여백으로 들어온 진입에 아무 id 나 실으면
    // 그 할 일을 열어 본 것으로 읽힌다.
    is WidgetEntry.Home -> logEvent(
        EVENT_WIDGET_OPENED,
        mapOf(
            PARAM_TARGET to TARGET_HOME,
            PARAM_REMAINING_COUNT to entry.remainingCount,
        ),
    )
}

/**
 * 하위 작업 수·완료한 하위 작업 수·쪼갬 여부와 부모 id 를 **비워서** 보낸다 — 위젯은 하위 작업을
 * 읽지 않아 그 값을 모르고, 0 을 실으면 "쪼개지 않은 할 일"이라는 거짓이 남는다. 위젯은 상위 할
 * 일만 다루므로 부모 id 도 없다. (`null` 파라미터는 전송 단계에서 빠진다.)
 */
internal fun AnalyticsHelper.logWidgetTaskStatusChanged(
    taskId: String,
    sizeAtCreation: Int?,
    isSample: Boolean,
) = logEvent(
    EVENT_TASK_STATUS_CHANGED,
    mapOf(
        PARAM_TASK_ID to taskId,
        PARAM_IS_SAMPLE to isSample,
        PARAM_PARENT_ID to null,
        PARAM_FROM to STATUS_ACTIVE,
        PARAM_TO to STATUS_DONE,
        PARAM_SIZE_AT_CREATION to sizeAtCreation,
        PARAM_IS_SPLIT to null,
        PARAM_SUBTASK_COUNT to null,
        PARAM_COMPLETED_SUBTASKS to null,
        PARAM_SOURCE to SOURCE_WIDGET,
    ),
)
