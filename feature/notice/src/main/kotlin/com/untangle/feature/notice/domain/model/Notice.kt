package com.untangle.feature.notice.domain.model

import java.time.Instant

internal data class Notice(
    val id: String,
    val title: String,
    val body: String,
    val imageUrl: String?,
    val createdAt: Instant,
    val isPersonal: Boolean,
    val isRead: Boolean = false,
)
