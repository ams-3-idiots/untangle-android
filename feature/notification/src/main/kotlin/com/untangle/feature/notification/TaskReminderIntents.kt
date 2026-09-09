package com.untangle.feature.notification

import android.net.Uri
import androidx.core.net.toUri

/**
 * 알림 인텐트가 할 일을 식별하는 축. id 를 extra 가 아니라 data URI 에 싣는 이유는
 * `PendingIntent` 동일성 판정이 extra 를 보지 않기 때문이다 — extra 에만 두면 요청 코드가 겹치는
 * 두 할 일이 서로의 알람을 취소한다.
 */
const val TASK_REMINDER_SCHEME: String = "untangle-reminder"

fun taskReminderUri(taskId: String): Uri = "$TASK_REMINDER_SCHEME://task/$taskId".toUri()

fun taskIdFromReminderUri(uri: Uri?): String? =
    uri?.takeIf { it.scheme == TASK_REMINDER_SCHEME }?.lastPathSegment
