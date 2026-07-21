package com.untangle.feature.login.domain.usecase

import com.untangle.feature.login.domain.model.LoginState
import com.untangle.feature.login.domain.repository.LoginRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

/** Streams the gate signal ([LoginState]) the [LoginGate] renders from. */
internal class ObserveLoginStateUseCase @Inject constructor(
    private val repository: LoginRepository,
) {
    operator fun invoke(): Flow<LoginState> = repository.loginState
}
