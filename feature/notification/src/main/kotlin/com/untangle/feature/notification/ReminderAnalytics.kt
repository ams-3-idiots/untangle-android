package com.untangle.feature.notification

import com.untangle.core.analytics.event.api.AnalyticsHelper

/**
 * 이 모듈 이벤트 택소노미의 단일 출처. 이름·키는 **BigQuery 컬럼 계약**이라 호출부마다 리터럴을
 * 적으면 한쪽만 바뀌어도 컴파일·테스트는 통과하고 데이터에서만 갈린다.
 */

private const val EVENT_REMINDER_SHOWN = "reminder_shown"
private const val EVENT_PUSH_SHOWN = "push_shown"

private const val PARAM_TASK_ID = "task_id"
private const val PARAM_DELAY_SECONDS = "delay_seconds"

private const val PARAM_IS_SAMPLE = "is_sample"
private const val PARAM_CAMPAIGN_TYPE = "campaign_type"
private const val PARAM_NOTIFICATION_ID = "notification_id"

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

internal fun AnalyticsHelper.logPushShown(campaignType: String, notificationId: String) = logEvent(
    type = EVENT_PUSH_SHOWN,
    params = mapOf(
        PARAM_CAMPAIGN_TYPE to campaignType,
        PARAM_NOTIFICATION_ID to notificationId,
    ),
)
