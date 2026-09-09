package com.untangle.core.common.time

import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * DB `tasks`의 시각 컬럼이 쓰는 포맷. 밀리초 3자리를 못박아 **사전순 정렬 = 시간순 정렬**이
 * 성립한다(불변식은 TimestampsTest가 고정).
 */
private val TIMESTAMP_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.ROOT)

fun Instant.toUtcIsoMillis(): String =
    atZone(ZoneOffset.UTC).format(TIMESTAMP_FORMAT)

fun utcNowIsoMillis(): String = Instant.now().toUtcIsoMillis()
