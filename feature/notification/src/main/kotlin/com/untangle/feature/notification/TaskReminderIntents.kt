package com.untangle.feature.notification

import android.net.Uri
import androidx.core.net.toUri

/**
 * 알람이 할 일을 식별하는 축. id 를 extra 가 아니라 data URI 에 싣는 이유는
 * `PendingIntent` 동일성 판정이 extra 를 보지 않기 때문이다 — extra 에만 두면 요청 코드가 겹치는
 * 두 할 일이 서로의 알람을 취소한다. 이 문자열은 링크가 아니라 알람 키다. 앱 업데이트가 예약된
 * 알람을 남기므로 형식을 바꾸면 지난 빌드가 건 알람을 교체·취소하지 못한다.
 */
internal fun taskReminderUri(taskId: String): Uri = "$TASK_REMINDER_SCHEME://task/$taskId".toUri()

internal fun taskIdFromReminderUri(uri: Uri?): String? =
    uri?.takeIf { it.scheme == TASK_REMINDER_SCHEME }?.lastPathSegment

private const val TASK_REMINDER_SCHEME: String = "untangle-reminder"
