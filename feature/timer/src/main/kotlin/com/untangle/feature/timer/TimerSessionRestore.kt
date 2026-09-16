package com.untangle.feature.timer

import android.os.SystemClock
import com.untangle.feature.timer.data.TimerSessionHolder
import com.untangle.feature.timer.data.repository.TimerSessionStore
import com.untangle.feature.timer.service.TimerCommands
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 프로세스가 죽은 뒤 저장된 세션을 되살린다. **앱이 포그라운드로 뜨는 시점에만** 불러야 한다 —
 * 백그라운드에서 foreground service를 올리면 시스템이 거부한다.
 */
@Singleton
class TimerSessionRestore @Inject internal constructor(
    private val store: TimerSessionStore,
    private val holder: TimerSessionHolder,
    private val commands: TimerCommands,
) {

    /** 여러 번 불려도 안전하다 — 홀더에 세션이 있으면 이미 돌고 있다는 뜻이다. */
    suspend fun restore() {
        if (holder.session.value != null) return
        val nowElapsed = SystemClock.elapsedRealtime()
        val session = store.restore(nowElapsed) ?: return
        // 서비스가 홀더에서 세션을 읽으므로 인텐트보다 먼저 채운다.
        holder.set(session, nowElapsed)
        commands.restore()
    }
}
