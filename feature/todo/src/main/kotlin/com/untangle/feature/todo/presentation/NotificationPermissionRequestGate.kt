package com.untangle.feature.todo.presentation

import com.untangle.feature.todo.domain.repository.NotificationPermissionRepository
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class NotificationPermissionRequestGate @Inject constructor() {
    private val mutex = Mutex()
    private var requested = false

    suspend fun tryRequest(notificationPermissionRepository: NotificationPermissionRepository): Boolean = mutex.withLock {
        if (requested) return@withLock false
        withContext(NonCancellable) {
            notificationPermissionRepository.tryRecordRequest().also { if (it) requested = true }
        }
    }
}
