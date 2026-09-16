package com.untangle.feature.timer.data

import com.untangle.feature.timer.domain.model.TimerSession
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 세션의 사본은 프로세스에 하나뿐이다 — 서비스가 쓰고 화면이 읽는다. 서비스 인스턴스가 재생성되어도
 * 이 값은 남으므로, 서비스는 세션 수명의 앵커이지 상태의 소유자가 아니다.
 */
@Singleton
internal class TimerSessionHolder @Inject constructor() {

    private val _session = MutableStateFlow<TimerSession?>(null)
    val session: StateFlow<TimerSession?> = _session.asStateFlow()

    fun set(session: TimerSession?) {
        _session.value = session
    }

    fun update(transform: (TimerSession) -> TimerSession) {
        _session.update { current -> current?.let(transform) }
    }
}
