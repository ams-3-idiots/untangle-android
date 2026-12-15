package com.untangle.feature.timer.domain.repository

import com.untangle.feature.timer.domain.model.TimerSession
import kotlinx.coroutines.flow.StateFlow

internal interface SessionRepository {

    val session: StateFlow<TimerSession?>

    val nowElapsed: StateFlow<Long>

    fun set(session: TimerSession?, nowElapsed: Long)

    suspend fun <T> withSessionLock(block: suspend () -> T): T

    fun tick(nowElapsed: Long)
}
