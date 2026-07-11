package com.untangle.feature.auth.domain.usecase

import com.untangle.feature.auth.domain.model.AuthState
import com.untangle.feature.auth.domain.repository.AuthRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

/** Streams the gate signal ([AuthState]) the [AuthGate] renders from. */
internal class ObserveAuthStateUseCase @Inject constructor(
    private val repository: AuthRepository,
) {
    operator fun invoke(): Flow<AuthState> = repository.authState
}
