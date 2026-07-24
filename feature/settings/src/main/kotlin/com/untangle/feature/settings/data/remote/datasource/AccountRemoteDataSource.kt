package com.untangle.feature.settings.data.remote.datasource

import com.untangle.core.network.checkResponse
import com.untangle.feature.settings.data.remote.service.AccountService
import javax.inject.Inject

/** Thin remote seam — `checkResponse` unwrap only; exceptions propagate to the Repository(단일 번역 지점). */
internal class AccountRemoteDataSource @Inject constructor(
    private val service: AccountService,
) {
    suspend fun deleteAccount() {
        checkResponse(service.deleteAccount())
    }
}
