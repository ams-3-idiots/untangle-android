package com.untangle.feature.settings.data.repository

import com.untangle.core.auth.TokenManager
import com.untangle.feature.settings.data.remote.datasource.AccountRemoteDataSource
import com.untangle.feature.settings.domain.repository.AccountRepository
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import javax.inject.Inject

internal class AccountRepositoryImpl @Inject constructor(
    private val remote: AccountRemoteDataSource,
    private val tokenManager: TokenManager,
) : AccountRepository {

    override suspend fun deleteAccount() {
        if (tokenManager.retryDeletedAccountCleanup()) return
        tokenManager.prepareAccountDeletion()
        remote.deleteAccount()
        withContext(NonCancellable) { tokenManager.forgetSession(accountDeleted = true) }
    }
}
