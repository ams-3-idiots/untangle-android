package com.untangle.feature.settings.domain.usecase

import com.untangle.feature.settings.domain.repository.AccountRepository
import javax.inject.Inject

/**
 * Delete the signed-in account (#150). Thin pass-through over [AccountRepository] (golden style,
 * `feature:todo` use cases) — depends only on the domain interface, never the impl.
 */
internal class DeleteAccountUseCase @Inject constructor(
    private val repository: AccountRepository,
) {
    suspend operator fun invoke(): Boolean = repository.deleteAccount()
}
