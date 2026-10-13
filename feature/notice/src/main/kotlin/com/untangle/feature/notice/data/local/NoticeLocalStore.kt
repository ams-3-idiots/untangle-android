package com.untangle.feature.notice.data.local

import com.untangle.core.auth.AuthState
import com.untangle.core.auth.TokenManager
import com.untangle.feature.notice.domain.model.Notice
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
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
        combine(
            noticeDao.observeNotices(),
            noticeDao.observeFetchState(),
            authenticatedAccountIdFlow(),
        ) { notices, fetchState, accountId ->
            if (accountId != null && fetchState?.accountId == accountId) {
                notices.map(NoticeEntity::toDomain)
            } else {
                emptyList()
            }
        }

    fun observeNotice(id: String): Flow<Notice?> =
        combine(
            noticeDao.observeNotice(id),
            noticeDao.observeFetchState(),
            authenticatedAccountIdFlow(),
        ) { notice, fetchState, accountId ->
            notice?.takeIf { accountId != null && fetchState?.accountId == accountId }?.toDomain()
        }

    fun observeHasFetchedNotices(): Flow<Boolean> =
        combine(noticeDao.observeFetchState(), authenticatedAccountIdFlow()) { fetchState, accountId ->
            accountId != null && fetchState?.accountId == accountId
        }

    fun authenticatedAccountId(): String? =
        tokenManager.userId.value.takeIf { tokenManager.authState.value == AuthState.Authenticated }

    suspend fun replaceIfCurrentAccount(accountId: String, notices: List<Notice>): Boolean = writeMutex.withLock {
        if (authenticatedAccountId() != accountId) return@withLock false
        noticeDao.replaceNotices(accountId, notices.map(Notice::toEntity))
        true
    }

    suspend fun markRead(id: String) = writeMutex.withLock {
        val accountId = authenticatedAccountId() ?: return@withLock
        if (noticeDao.fetchedAccountId() == accountId) noticeDao.markRead(id)
    }

    suspend fun reconcileAccountState() = writeMutex.withLock {
        when (tokenManager.authState.value) {
            AuthState.Loading -> Unit
            AuthState.Unauthenticated -> db.clearAllTables()
            AuthState.Authenticated -> {
                val accountId = tokenManager.userId.value
                val storedAccountId = noticeDao.fetchedAccountId()
                if (storedAccountId != null && storedAccountId != accountId) db.clearAllTables()
            }
        }
    }

    private fun authenticatedAccountIdFlow(): Flow<String?> =
        combine(tokenManager.authState, tokenManager.userId) { authState, accountId ->
            accountId.takeIf { authState == AuthState.Authenticated }
        }
}
