package com.untangle.feature.notice.domain.repository

import com.untangle.feature.notice.domain.model.Notice

internal interface NoticeRepository {
    suspend fun fetchNotices(): Result<List<Notice>>
}
