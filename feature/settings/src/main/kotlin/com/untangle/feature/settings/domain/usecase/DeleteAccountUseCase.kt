package com.untangle.feature.settings.domain.usecase

import com.untangle.feature.settings.domain.repository.AccountRepository
import javax.inject.Inject

/** Thin pass-through over [AccountRepository]. */
internal class DeleteAccountUseCase @Inject constructor(
    private val repository: AccountRepository,
) {
    suspend operator fun invoke(): Boolean = repository.deleteAccount()
}
