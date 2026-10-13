package com.untangle.feature.notice.domain.repository

import com.untangle.feature.notice.domain.model.NoticeFetchResult

internal interface NoticeRepository {
    suspend fun fetchNotices(): NoticeFetchResult
}
