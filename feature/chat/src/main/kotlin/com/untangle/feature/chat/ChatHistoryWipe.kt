package com.untangle.feature.chat

import android.util.Log
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.datastore.user.UserPreferencesDataSource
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
 * 판정은 전이가 아니라 상태다 — prefs clear 직후 죽어도 다음 콜드 스타트의 첫 방출이 마저 비운다.
 * 남기면 다음 계정의 첫 턴이 사라진 `server_session_id`로 404를 받는다.
 */
@Singleton
class ChatHistoryWipe internal constructor(
    private val prefs: UserPreferencesDataSource,
    private val db: ChatDatabase,
    private val scope: CoroutineScope,
) {

    @Inject
    internal constructor(
        prefs: UserPreferencesDataSource,
        db: ChatDatabase,
    ) : this(
        prefs = prefs,
        db = db,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    )

    private val started = AtomicBoolean(false)

    fun start() {
        if (!started.compareAndSet(false, true)) return
        scope.launch {
            prefs.session.filter { it == null }.collect { wipe() }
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
