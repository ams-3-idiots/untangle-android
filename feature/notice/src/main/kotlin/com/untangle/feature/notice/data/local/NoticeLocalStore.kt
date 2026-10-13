package com.untangle.feature.notice.data.local

import com.untangle.core.auth.AuthState
import com.untangle.core.auth.TokenManager
import com.untangle.feature.notice.domain.model.Notice
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
@OptIn(ExperimentalCoroutinesApi::class)
internal class NoticeLocalStore @Inject constructor(
    private val tokenManager: TokenManager,
    private val db: NoticeDatabase,
    private val noticeDao: NoticeDao,
) {
    private val writeMutex = Mutex()

    fun observeNotices(): Flow<List<Notice>> =
        authenticatedSessionInstanceIdFlow().flatMapLatest { sessionInstanceId ->
            if (sessionInstanceId == null) {
                flowOf(emptyList())
            } else {
                noticeDao.observeNotices(sessionInstanceId).map { notices -> notices.map(NoticeEntity::toDomain) }
            }
        }

    fun observeNotice(id: String): Flow<Notice?> =
        authenticatedSessionInstanceIdFlow().flatMapLatest { sessionInstanceId ->
            if (sessionInstanceId == null) {
                flowOf(null)
            } else {
                noticeDao.observeNotice(id, sessionInstanceId).map { notice -> notice?.toDomain() }
            }
        }

    fun observeHasFetchedNotices(): Flow<Boolean> =
        authenticatedSessionInstanceIdFlow().flatMapLatest { sessionInstanceId ->
            if (sessionInstanceId == null) {
                flowOf(false)
            } else {
                noticeDao.observeHasFetchedNotices(sessionInstanceId)
            }
        }

    fun authenticatedSessionInstanceId(): String? = tokenManager.authenticatedSessionInstanceId()

    suspend fun replaceIfCurrentSession(sessionInstanceId: String, notices: List<Notice>): Boolean = writeMutex.withLock {
        if (authenticatedSessionInstanceId() != sessionInstanceId) return@withLock false
        noticeDao.replaceNotices(sessionInstanceId, notices.map(Notice::toEntity))
        if (authenticatedSessionInstanceId() != sessionInstanceId) return@withLock false
        true
    }

    suspend fun markRead(id: String) = writeMutex.withLock {
        val sessionInstanceId = authenticatedSessionInstanceId() ?: return@withLock
        if (noticeDao.fetchedSessionInstanceId() == sessionInstanceId) noticeDao.markRead(id)
    }

    suspend fun reconcileAccountState() = writeMutex.withLock {
        if (tokenManager.authState.value == AuthState.Loading) return@withLock
        val sessionInstanceId = authenticatedSessionInstanceId()
        val fetchedSessionInstanceId = noticeDao.fetchedSessionInstanceId()
        if (sessionInstanceId == null || fetchedSessionInstanceId?.let { it != sessionInstanceId } == true) {
            db.clearAllTables()
        }
    }

    private fun authenticatedSessionInstanceIdFlow(): Flow<String?> =
        combine(tokenManager.authState, tokenManager.sessionInstanceId) { authState, sessionInstanceId ->
            sessionInstanceId.takeIf { authState == AuthState.Authenticated }
        }.distinctUntilChanged()
}
