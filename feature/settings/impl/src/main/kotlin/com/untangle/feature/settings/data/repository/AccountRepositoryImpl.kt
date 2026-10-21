package com.untangle.feature.settings.data.repository

import android.util.Log
import com.untangle.core.auth.TokenManager
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.network.error.HttpResponseException
import com.untangle.feature.settings.data.remote.datasource.AccountRemoteDataSource
import com.untangle.feature.settings.domain.repository.AccountRepository
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.IOException
import javax.inject.Inject

internal class AccountRepositoryImpl @Inject constructor(
    private val remote: AccountRemoteDataSource,
    private val tokenManager: TokenManager,
) : AccountRepository {

    override suspend fun deleteAccount(): Boolean = runCatchingCancellable {
        if (!tokenManager.retryDeletedAccountCleanup()) {
            remote.deleteAccount()
            withContext(NonCancellable) { tokenManager.forgetSession(accountDeleted = true) }
        }
        true
    }.getOrElse { error ->
        when (error) {
            is HttpResponseException -> Log.w(TAG, "account deletion rejected (${error.rawCode})")
            is IOException -> Log.w(TAG, "account deletion failed — transport")
            else -> Log.w(TAG, "account deletion or local cleanup failed")
        }
        false
    }

    private companion object {
        const val TAG = "UntangleAccount"
    }
}
