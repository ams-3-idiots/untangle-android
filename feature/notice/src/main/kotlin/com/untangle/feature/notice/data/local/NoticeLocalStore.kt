package com.untangle.feature.notice.data.local

import com.untangle.core.auth.AuthState
import com.untangle.core.auth.TokenManager
import com.untangle.feature.notice.domain.model.Notice
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class NoticeLocalStore @Inject constructor(
    private val tokenManager: TokenManager,
    private val db: NoticeDatabase,
    private val noticeDao: NoticeDao,
) {
    private val writeMutex = Mutex()

    fun observeNotices(): Flow<List<Notice>> =
        noticeDao.observeNotices().map { notices -> notices.map(NoticeEntity::toDomain) }

    fun observeNotice(id: String): Flow<Notice?> =
        noticeDao.observeNotice(id).map { it?.toDomain() }

    fun observeHasFetchedNotices(): Flow<Boolean> = noticeDao.observeHasFetchedNotices()

    suspend fun replaceIfAuthenticated(notices: List<Notice>): Boolean = writeMutex.withLock {
        if (tokenManager.authState.value != AuthState.Authenticated) return@withLock false
        noticeDao.replaceNotices(notices.map(Notice::toEntity))
        true
    }

    suspend fun markRead(id: String) = writeMutex.withLock {
        noticeDao.markRead(id)
    }

    suspend fun clear() = writeMutex.withLock {
        db.clearAllTables()
    }
}
