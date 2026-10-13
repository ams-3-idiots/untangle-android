package com.untangle.feature.notice.data.remote.dto

import com.untangle.feature.notice.domain.model.Notice
import com.untangle.feature.notice.domain.model.NoticeFetchFailureReason
import com.untangle.feature.notice.domain.model.NoticeFetchResult
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException
import java.util.UUID

internal fun NoticeResponseDto.toFetchResult(): NoticeFetchResult {
    val dtos = notices ?: return NoticeFetchResult.Failure(NoticeFetchFailureReason.INVALID_RESPONSE)
    val mapped = dtos.mapNotNull { it.toNotice() }
    if (dtos.isNotEmpty() && mapped.isEmpty()) {
        return NoticeFetchResult.Failure(NoticeFetchFailureReason.INVALID_RESPONSE)
    }
    return NoticeFetchResult.Success(mapped)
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
