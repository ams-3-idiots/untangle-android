package com.untangle.feature.notification

import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.auth.AccountDeletionPreparer
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.feature.notification.data.local.NotificationDataStore
import com.untangle.feature.notification.data.remote.datasource.NotificationInstallationRemoteDataSource
import javax.inject.Inject

internal class PushUnregistration @Inject constructor(
    private val store: NotificationDataStore,
    private val remote: NotificationInstallationRemoteDataSource,
    private val crashReporter: CrashReporter,
) : AccountDeletionPreparer {

    override suspend fun prepare(accountId: String) {
        runCatchingCancellable {
            val installationId = store.currentId() ?: return
            remote.deleteInstallation(installationId, accountId)
        }.onFailure(crashReporter::recordException)
    }
}
