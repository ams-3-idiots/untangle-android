package com.untangle.feature.notification

import com.untangle.core.analytics.event.api.AnalyticsHelper

/**
 * 이 모듈 이벤트 택소노미의 단일 출처. 이름·키는 **BigQuery 컬럼 계약**이라 호출부마다 리터럴을
 * 적으면 한쪽만 바뀌어도 컴파일·테스트는 통과하고 데이터에서만 갈린다.
 */

private const val EVENT_REMINDER_SHOWN = "reminder_shown"
private const val EVENT_REMINDER_OPENED = "reminder_opened"

private const val PARAM_TASK_ID = "task_id"
private const val PARAM_DELAY_SECONDS = "delay_seconds"

/** `task_id`를 싣는 모든 이벤트가 함께 싣는다 — 샘플 할 일의 이벤트를 걸러 셀 수 있어야 한다. */
private const val PARAM_IS_SAMPLE = "is_sample"

/** @param delaySeconds 예약 시각 대비 실제 게시가 늦은 초 — 비정확 알람의 지연을 보는 값이다. */
internal fun AnalyticsHelper.logReminderShown(
    taskId: String,
    isSample: Boolean,
    delaySeconds: Long,
    scheduledAt: String,
) = logEvent(
    type = EVENT_REMINDER_SHOWN,
    params = mapOf(
        PARAM_TASK_ID to taskId,
        PARAM_IS_SAMPLE to isSample,
        PARAM_DELAY_SECONDS to delaySeconds,
        "reservation_id" to reminderReservationId(taskId, scheduledAt),
        "scheduled_at_ms" to java.time.Instant.parse(scheduledAt).toEpochMilli(),
    ),
)

/** 알림 탭은 `app`이 인텐트를 받는 자리에서만 알 수 있어 이 함수만 공개다. */
fun AnalyticsHelper.logReminderOpened(
    taskId: String,
    isSample: Boolean,
    reservationId: String? = null,
) = logEvent(
    type = EVENT_REMINDER_OPENED,
    params = mapOf(PARAM_TASK_ID to taskId, PARAM_IS_SAMPLE to isSample, "reservation_id" to reservationId),
)

internal fun reminderReservationId(taskId: String, scheduledAt: String): String =
    "$taskId:${java.time.Instant.parse(scheduledAt).toEpochMilli()}"

internal fun AnalyticsHelper.logReminderSchedule(
    taskId: String,
    isSample: Boolean,
    at: Long,
    scheduled: Boolean,
) = logEvent(
    if (scheduled) "reminder_scheduled" else "reminder_schedule_cancelled",
    mapOf(
        PARAM_TASK_ID to taskId,
        PARAM_IS_SAMPLE to isSample,
        "reservation_id" to "$taskId:$at",
        "scheduled_at_ms" to at,
    ),
)
