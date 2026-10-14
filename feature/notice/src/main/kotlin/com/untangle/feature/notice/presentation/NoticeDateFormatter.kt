package com.untangle.feature.notice.presentation

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

internal fun Instant.toNoticeListDate(
    pattern: String,
    zoneId: ZoneId = ZoneId.systemDefault(),
): String = DateTimeFormatter.ofPattern(pattern).format(atZone(zoneId))

internal fun Instant.toNoticeDetailDate(
    pattern: String,
    zoneId: ZoneId = ZoneId.systemDefault(),
): String = DateTimeFormatter.ofPattern(pattern).format(atZone(zoneId))
