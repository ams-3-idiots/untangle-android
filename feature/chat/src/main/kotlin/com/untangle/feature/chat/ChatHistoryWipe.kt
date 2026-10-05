package com.untangle.feature.chat

import android.util.Log
import com.untangle.core.auth.AuthState
import com.untangle.core.auth.TokenManager
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.feature.chat.data.local.ChatDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 판정은 전이가 아니라 상태다 — 지우는 도중 죽어도 다음 실행의 하이드레이션 뒤 마저 비운다([AuthState.Loading]은 비우지 않는다).
 * 남기면 다음 계정의 첫 턴이 사라진 `server_session_id`로 404를 받는다.
 */
@Singleton
class ChatHistoryWipe internal constructor(
    private val tokenManager: TokenManager,
    private val db: ChatDatabase,
    private val scope: CoroutineScope,
) {

    @Inject
    internal constructor(
        tokenManager: TokenManager,
        db: ChatDatabase,
    ) : this(
        tokenManager = tokenManager,
        db = db,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    )

    private val started = AtomicBoolean(false)

    fun start() {
        if (!started.compareAndSet(false, true)) return
        scope.launch {
            tokenManager.authState.filter { it == AuthState.Unauthenticated }.collect { wipe() }
        }
    }

    // 던지면 로그아웃 콜드 스타트마다 크래시 루프가 된다 — 로그인 화면조차 뜨지 못한다.
    private fun wipe() {
        runCatchingCancellable { db.clearAllTables() }
            .onFailure { Log.w(TAG, "chat history wipe failed", it) }
    }

    private companion object {
        const val TAG = "UntangleChat"
    }
}
