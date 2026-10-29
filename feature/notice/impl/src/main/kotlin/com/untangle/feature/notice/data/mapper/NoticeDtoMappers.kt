package com.untangle.feature.notice.data.mapper

import com.untangle.feature.notice.data.remote.dto.NoticeDto
import com.untangle.feature.notice.data.remote.dto.NoticeResponseDto
import com.untangle.feature.notice.domain.model.Notice
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException
import java.util.UUID

internal fun NoticeResponseDto.toNotices(): List<Notice> {
    val dtos = checkNotNull(notices) { "notices missing" }
    val mapped = dtos.mapNotNull { it.toNotice() }
    check(dtos.isEmpty() || mapped.isNotEmpty()) { "no valid notice" }
    return mapped
}

private fun NoticeDto.toNotice(): Notice? {
    val rawId = id ?: return null
    val noticeId = try {
        UUID.fromString(rawId).toString()
    } catch (_: IllegalArgumentException) {
        return null
    }
    if (!noticeId.equals(rawId, ignoreCase = true)) return null
    val rawCreatedAt = createdAt ?: return null
    val noticeCreatedAt = try {
        OffsetDateTime.parse(rawCreatedAt).toInstant()
    } catch (_: DateTimeParseException) {
        return null
    }
    return Notice(
        id = noticeId,
        title = title.orEmpty(),
        body = body.orEmpty(),
        imageUrl = imageUrl?.takeIf { it.isNotBlank() },
        createdAt = noticeCreatedAt,
        isPersonal = personal ?: false,
    )
}
