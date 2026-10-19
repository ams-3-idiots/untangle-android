package com.untangle.feature.notice.data.local

import com.untangle.core.auth.AuthState
import com.untangle.core.auth.TokenManager
import com.untangle.feature.notice.data.mapper.toDomain
import com.untangle.feature.notice.data.mapper.toEntity
import com.untangle.feature.notice.domain.model.Notice
import dagger.Lazy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class NoticeLocalStore @Inject constructor(
    // Lazy: TokenManager가 등록된 삭제로 이 클래스를 주입받아 바로 받으면 순환이다.
    private val tokenManager: Lazy<TokenManager>,
    private val db: NoticeDatabase,
    private val noticeDao: NoticeDao,
) {
    private val writeMutex = Mutex()

    fun observeNotices(): Flow<List<Notice>> =
        noticeDao.observeNotices().map { notices -> notices.map(NoticeEntity::toDomain) }

    suspend fun replaceIfAuthenticated(notices: List<Notice>): Boolean = writeMutex.withLock {
        if (tokenManager.get().authState.value != AuthState.Authenticated) return@withLock false
        noticeDao.replaceNotices(notices.map(Notice::toEntity))
        true
    }

    suspend fun markRead(id: String) = writeMutex.withLock {
        noticeDao.markRead(id)
    }

    suspend fun clear() = writeMutex.withLock {
        withContext(Dispatchers.IO) { db.clearAllTables() }
    }
}
