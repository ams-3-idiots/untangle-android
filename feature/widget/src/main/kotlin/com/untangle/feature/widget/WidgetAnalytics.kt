package com.untangle.feature.widget

import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.feature.widget.domain.model.STATUS_ACTIVE
import com.untangle.feature.widget.domain.model.STATUS_DONE
import com.untangle.feature.widget.domain.model.WidgetKind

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
private const val EVENT_WIDGET_LAST_REMOVED = "widget_last_removed"

/**
 * `:feature:todo` 의 것과 **이름도 키도 같다** — 두 모듈이 같은 분석 컬럼에 쓴다. 한쪽을 고치면
 * 다른 쪽도 함께 고친다.
 */
private const val EVENT_TASK_STATUS_CHANGED = "task_status_changed"

/** 더는 쓰지 않는 사용자 속성 — 업데이트 전에 남은 값을 비울 때만 이름을 쓴다. */
private const val USER_PROPERTY_WIDGET_COUNT = "widget_count"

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
private const val PARAM_WIDGET_KIND = "widget_kind"

private const val SOURCE_WIDGET = "widget"

/** 비우지 않으면 분석 도구에 마지막 값이 남아 지금 보유 수처럼 읽힌다. */
internal fun AnalyticsHelper.clearWidgetCount() = setUserProperty(USER_PROPERTY_WIDGET_COUNT, null)

internal fun AnalyticsHelper.logWidgetPlaced(kind: WidgetKind) =
    logEvent(EVENT_WIDGET_PLACED, mapOf(PARAM_WIDGET_KIND to kind.wire))

internal fun AnalyticsHelper.logWidgetRemoved(kind: WidgetKind) =
    logEvent(EVENT_WIDGET_REMOVED, mapOf(PARAM_WIDGET_KIND to kind.wire))

/** [logWidgetPlaced]와 짝을 이뤄 종류별 보유 여부를 복원하게 한다 — `widget_removed`는 마지막 위젯인지 가르지 않는다. */
internal fun AnalyticsHelper.logWidgetLastRemoved(kind: WidgetKind) =
    logEvent(EVENT_WIDGET_LAST_REMOVED, mapOf(PARAM_WIDGET_KIND to kind.wire))

/**
 * 하위 작업 수·완료한 하위 작업 수·쪼갬 여부와 부모 id 를 **비워서** 보낸다 — 위젯은 하위 작업을
 * 읽지 않아 그 값을 모르고, 0 을 실으면 "쪼개지 않은 할 일"이라는 거짓이 남는다. 위젯은 상위 할
 * 일만 다루므로 부모 id 도 없다. (`null` 파라미터는 전송 단계에서 빠진다.)
 */
internal fun AnalyticsHelper.logWidgetTaskStatusChanged(
    taskId: String,
    sizeAtCreation: Int?,
    isSample: Boolean,
    kind: WidgetKind,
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
        PARAM_WIDGET_KIND to kind.wire,
    ),
)
