package com.untangle.feature.notice.data.local

import com.untangle.core.auth.AuthState
import com.untangle.core.auth.TokenManager
import com.untangle.feature.notice.domain.model.Notice
import java.util.UUID
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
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
    private val validSessionGeneration = MutableStateFlow<Long?>(null)
    private val activeStorageOwnerId = MutableStateFlow<String?>(null)
    private var initialized = false
    private var requiresClear = false
    private var observedSessionGeneration: Long? = null

    fun observeNotices(): Flow<List<Notice>> =
        queryStorageOwnerId().flatMapLatest { storageOwnerId ->
            if (storageOwnerId == null) {
                flowOf(emptyList())
            } else {
                noticeDao.observeNotices(storageOwnerId).map { notices -> notices.map(NoticeEntity::toDomain) }
            }
        }

    fun observeNotice(id: String): Flow<Notice?> =
        queryStorageOwnerId().flatMapLatest { storageOwnerId ->
            if (storageOwnerId == null) {
                flowOf(null)
            } else {
                noticeDao.observeNotice(id, storageOwnerId).map { notice -> notice?.toDomain() }
            }
        }

    fun observeHasFetchedNotices(): Flow<Boolean> =
        queryStorageOwnerId().flatMapLatest { storageOwnerId ->
            if (storageOwnerId == null) {
                flowOf(false)
            } else {
                noticeDao.observeHasFetchedNotices(storageOwnerId)
            }
        }

    fun authenticatedSessionGeneration(): Long? = tokenManager.authenticatedSessionGeneration()

    suspend fun replaceIfCurrentSession(generation: Long, notices: List<Notice>): Boolean = writeMutex.withLock {
        if (authenticatedSessionGeneration() != generation) return@withLock false
        if (!prepareAuthenticatedSession(generation)) return@withLock false
        val storageOwnerId = checkNotNull(activeStorageOwnerId.value)
        noticeDao.replaceNotices(storageOwnerId, notices.map(Notice::toEntity))
        if (authenticatedSessionGeneration() != generation) {
            invalidateStorage()
            return@withLock false
        }
        validSessionGeneration.value = generation
        true
    }

    suspend fun markRead(id: String) = writeMutex.withLock {
        val generation = authenticatedSessionGeneration() ?: return@withLock
        if (validSessionGeneration.value == generation) noticeDao.markRead(id)
    }

    suspend fun reconcileAccountState() = writeMutex.withLock {
        while (tokenManager.authState.value != AuthState.Loading) {
            val generation = authenticatedSessionGeneration()
            if (generation == null) {
                invalidateStorage()
                clearPendingStorage()
                if (authenticatedSessionGeneration() == null) return@withLock
            } else {
                if (prepareAuthenticatedSession(generation)) return@withLock
            }
        }
    }

    private suspend fun prepareAuthenticatedSession(generation: Long): Boolean {
        if (!initialized) {
            activeStorageOwnerId.value = noticeDao.fetchedStorageOwnerId() ?: newStorageOwnerId()
            observedSessionGeneration = generation
            initialized = true
        } else if (observedSessionGeneration != generation) {
            invalidateStorage()
        }
        clearPendingStorage()
        if (authenticatedSessionGeneration() != generation) return false
        observedSessionGeneration = generation
        validSessionGeneration.value = generation
        return true
    }

    private fun invalidateStorage() {
        if (!requiresClear) activeStorageOwnerId.value = newStorageOwnerId()
        initialized = true
        requiresClear = true
        validSessionGeneration.value = null
    }

    private suspend fun clearPendingStorage() {
        if (!requiresClear) return
        db.clearAllTables()
        requiresClear = false
        observedSessionGeneration = tokenManager.sessionGeneration.value
    }

    private fun queryStorageOwnerId(): Flow<String?> =
        combine(
            tokenManager.authState,
            tokenManager.sessionGeneration,
            validSessionGeneration,
            activeStorageOwnerId,
        ) { authState, currentGeneration, validGeneration, storageOwnerId ->
            storageOwnerId.takeIf {
                authState == AuthState.Authenticated && validGeneration == currentGeneration
            }
        }.distinctUntilChanged()

    private fun newStorageOwnerId(): String = UUID.randomUUID().toString()
}
