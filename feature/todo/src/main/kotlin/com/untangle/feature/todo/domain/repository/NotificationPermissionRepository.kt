package com.untangle.feature.todo.domain.repository

internal interface NotificationPermissionRepository {
    suspend fun tryRecordRequest(): Boolean
}
