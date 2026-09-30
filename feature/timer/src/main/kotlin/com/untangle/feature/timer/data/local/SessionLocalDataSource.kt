package com.untangle.feature.timer.data.local

import com.untangle.feature.timer.domain.model.TimerSession
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 세션의 사본은 프로세스에 하나뿐이다 — 서비스가 쓰고 화면이 읽는다. 서비스 인스턴스가 재생성되어도
 * 이 값은 남으므로, 서비스는 세션 수명의 앵커이지 상태의 소유자가 아니다.
 *
 * 단조 시각도 여기서 함께 방출한다 — 읽는 쪽이 시계를 따로 읽으면 세션과 시각이 다른 순간을 가리킨다.
 */
@Singleton
internal class SessionLocalDataSource @Inject constructor() {

    private val mutex = Mutex()

    suspend fun <T> withSessionLock(block: suspend () -> T): T = mutex.withLock { block() }

    private val _session = MutableStateFlow<TimerSession?>(null)
    val session: StateFlow<TimerSession?> = _session.asStateFlow()

    /** 유닛 테스트에서 `SystemClock`을 부를 수 없어 초기값은 0이다 — 세션이 없는 동안 읽는 쪽이 없다. */
    private val _nowElapsed = MutableStateFlow(0L)
    val nowElapsed: StateFlow<Long> = _nowElapsed.asStateFlow()

    /** 시각을 먼저 쓴다 — 세션이 먼저 방출되면 구독자가 새 세션을 옛 시각으로 읽는 순간이 생긴다. */
    fun set(session: TimerSession?, nowElapsed: Long) {
        _nowElapsed.value = nowElapsed
        _session.value = session
    }

    fun tick(nowElapsed: Long) {
        _nowElapsed.value = nowElapsed
    }
}
