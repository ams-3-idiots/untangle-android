package com.untangle.feature.sync.data.remote.dto

import com.untangle.core.common.time.toUtcIsoMillis
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException

/**
 * 서버 시각은 offset 이 붙은 ISO-8601 이고 Room 은 UTC 밀리초 한 포맷만 담는다. 포맷이 갈리면
 * "사전순 = 시간순"이라는 정렬 전제가 깨져 `created_at`으로 정렬하는 계획 탭 배치와 올려보내기 순서가 조용히 틀어진다.
 *
 * 읽지 못한 값은 null 이다 — 지어낸 시각을 저장하는 대신 그 행을 적용하지 않는다.
 */
internal fun String.toRoomTimestampOrNull(): String? = try {
    OffsetDateTime.parse(this).toInstant().toUtcIsoMillis()
} catch (e: DateTimeParseException) {
    null
}

/**
 * 서버는 64비트, Room 은 32비트다. 잘라서 저장하면 누적 집중 시간이 조용히 틀어지므로 범위를
 * 넘는 값은 null 로 돌려 그 행을 보류하게 한다.
 */
internal fun Long.toRoomFocusedSecondsOrNull(): Int? =
    if (this in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()) toInt() else null
