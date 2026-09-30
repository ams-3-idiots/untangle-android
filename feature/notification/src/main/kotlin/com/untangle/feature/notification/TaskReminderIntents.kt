package com.untangle.feature.notification

import android.net.Uri
import androidx.core.net.toUri

/**
 * 알림 인텐트가 할 일을 식별하는 축. id 를 extra 가 아니라 data URI 에 싣는 이유는
 * `PendingIntent` 동일성 판정이 extra 를 보지 않기 때문이다 — extra 에만 두면 요청 코드가 겹치는
 * 두 할 일이 서로의 알람을 취소한다.
 */
const val TASK_REMINDER_SCHEME: String = "untangle-reminder"

internal const val IS_SAMPLE_QUERY = "is_sample"

fun taskReminderUri(taskId: String): Uri = "$TASK_REMINDER_SCHEME://task/$taskId".toUri()

fun taskIdFromReminderUri(uri: Uri?): String? =
    uri?.takeIf { it.scheme == TASK_REMINDER_SCHEME }?.lastPathSegment

/** `app`은 DB를 읽지 않아, 알림 탭의 샘플 여부는 게시 시점에 URI 에 실어 둔 값으로만 안다. */
fun isSampleFromReminderUri(uri: Uri?): Boolean = uri?.getQueryParameter(IS_SAMPLE_QUERY) == "true"
