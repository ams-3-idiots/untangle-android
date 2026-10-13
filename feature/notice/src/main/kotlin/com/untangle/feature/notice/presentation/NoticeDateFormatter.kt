package com.untangle.feature.notice.presentation

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val listDateFormatter = DateTimeFormatter.ofPattern("M월 d일", Locale.KOREAN)
private val detailDateFormatter = DateTimeFormatter.ofPattern("yyyy년 M월 d일", Locale.KOREAN)

internal fun Instant.toNoticeListDate(
    zoneId: ZoneId = ZoneId.systemDefault(),
): String = listDateFormatter.format(atZone(zoneId))

internal fun Instant.toNoticeDetailDate(
    zoneId: ZoneId = ZoneId.systemDefault(),
): String = detailDateFormatter.format(atZone(zoneId))
