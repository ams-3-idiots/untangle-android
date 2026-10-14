package com.untangle.feature.todo.data.repository

import com.untangle.core.datastore.settings.SettingsPreferencesDataSource
import com.untangle.feature.todo.domain.repository.NotificationPermissionRepository
import javax.inject.Inject

internal class NotificationPermissionRepositoryImpl @Inject constructor(
    private val settingsPreferencesDataSource: SettingsPreferencesDataSource,
) : NotificationPermissionRepository {

    override suspend fun tryRecordRequest(): Boolean =
        settingsPreferencesDataSource.tryIncrementNotificationPermissionRequestCount(MAX_PERMISSION_REQUESTS)

    private companion object {
        const val MAX_PERMISSION_REQUESTS = 2
    }
}
