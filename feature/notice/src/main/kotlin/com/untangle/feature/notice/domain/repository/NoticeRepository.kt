package com.untangle.feature.notice.domain.repository

import com.untangle.feature.notice.domain.model.Notice
import kotlinx.coroutines.flow.Flow

internal interface NoticeRepository {
    fun observeNotices(): Flow<List<Notice>>
    fun observeNotice(id: String): Flow<Notice?>
    fun observeHasFetchedNotices(): Flow<Boolean>
    suspend fun fetchNotices(): Result<List<Notice>>
    suspend fun markRead(id: String)
}
