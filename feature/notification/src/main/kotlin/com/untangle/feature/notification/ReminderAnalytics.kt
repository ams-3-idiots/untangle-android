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

/** @param delaySeconds 예약 시각 대비 실제 게시가 늦은 초 — 비정확 알람의 지연을 보는 값이다. */
internal fun AnalyticsHelper.logReminderShown(taskId: String, delaySeconds: Long) = logEvent(
    type = EVENT_REMINDER_SHOWN,
    params = mapOf(
        PARAM_TASK_ID to taskId,
        PARAM_DELAY_SECONDS to delaySeconds,
    ),
)

/** 알림 탭은 `app`이 인텐트를 받는 자리에서만 알 수 있어 이 함수만 공개다. */
fun AnalyticsHelper.logReminderOpened(taskId: String) = logEvent(
    type = EVENT_REMINDER_OPENED,
    params = mapOf(PARAM_TASK_ID to taskId),
)
