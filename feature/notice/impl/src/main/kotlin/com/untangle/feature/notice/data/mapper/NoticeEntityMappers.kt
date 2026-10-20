package com.untangle.feature.notice.data.mapper

import com.untangle.feature.notice.data.local.NoticeEntity
import com.untangle.feature.notice.domain.model.Notice
import java.time.Instant

internal fun Notice.toEntity(): NoticeEntity = NoticeEntity(
    id = id,
    title = title,
    body = body,
    imageUrl = imageUrl,
    createdAtEpochMillis = createdAt.toEpochMilli(),
    isPersonal = isPersonal,
    isRead = isRead,
)

internal fun NoticeEntity.toDomain(): Notice = Notice(
    id = id,
    title = title,
    body = body,
    imageUrl = imageUrl,
    createdAt = Instant.ofEpochMilli(createdAtEpochMillis),
    isPersonal = isPersonal,
    isRead = isRead,
)
