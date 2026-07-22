package com.untangle.feature.settings.data.remote.datasource

import com.untangle.core.network.checkResponse
import com.untangle.feature.settings.data.remote.service.AccountService
import javax.inject.Inject

/**
 * Thin remote seam (api-dto-code-gen §4.5): calls [AccountService] and unwraps the [Response]
 * via `checkResponse` only. It returns [Unit] and lets exceptions propagate untouched — the
 * `runCatching` in [com.untangle.feature.settings.data.repository.AccountRepositoryImpl] is the
 * single failure-translation point (`HttpResponseException` for non-2xx / `IOException` for
 * offline / other for unexpected failures).
 */
internal class AccountRemoteDataSource @Inject constructor(
    private val service: AccountService,
) {
    suspend fun deleteAccount() {
        // checkResponse(Response<Unit>): 2xx (incl. 204) → Unit; non-2xx → HttpResponseException;
        // IOException propagates as-is.
        checkResponse(service.deleteAccount())
    }
}
