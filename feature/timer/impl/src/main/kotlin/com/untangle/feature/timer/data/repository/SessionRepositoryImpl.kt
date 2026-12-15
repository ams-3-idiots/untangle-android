package com.untangle.feature.timer.data.repository

import com.untangle.feature.timer.data.local.SessionLocalDataSource
import com.untangle.feature.timer.domain.model.TimerSession
import kotlinx.coroutines.flow.StateFlow
import com.untangle.feature.timer.domain.repository.SessionRepository
import javax.inject.Inject

internal class SessionRepositoryImpl @Inject constructor(
    private val local: SessionLocalDataSource,
) : SessionRepository {

    override val session: StateFlow<TimerSession?> = local.session

    override val nowElapsed: StateFlow<Long> = local.nowElapsed

    override fun set(session: TimerSession?, nowElapsed: Long) = local.set(session, nowElapsed)

    override suspend fun <T> withSessionLock(block: suspend () -> T): T = local.withSessionLock(block)

    override fun tick(nowElapsed: Long) = local.tick(nowElapsed)
}
