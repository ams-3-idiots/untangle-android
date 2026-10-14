package com.untangle.feature.notice

import android.util.Log
import com.untangle.core.auth.AuthState
import com.untangle.core.auth.TokenManager
import com.untangle.feature.notice.data.local.NoticeLocalStore
import java.util.concurrent.CancellationException
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch

@Singleton
class NoticeStorageWipe internal constructor(
    private val tokenManager: TokenManager,
    private val noticeLocalStore: NoticeLocalStore,
    private val scope: CoroutineScope,
) {
    @Inject
    internal constructor(
        tokenManager: TokenManager,
        noticeLocalStore: NoticeLocalStore,
    ) : this(
        tokenManager = tokenManager,
        noticeLocalStore = noticeLocalStore,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    )

    private val started = AtomicBoolean(false)

    fun start() {
        if (!started.compareAndSet(false, true)) return
        scope.launch {
            tokenManager.authState.filter { it == AuthState.Unauthenticated }.collect { wipe() }
        }
    }

    private suspend fun wipe() {
        try {
            noticeLocalStore.clear()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (throwable: Throwable) {
            Log.w(TAG, "notice storage wipe failed", throwable)
        }
    }

    private companion object {
        const val TAG = "UntangleNotice"
    }
}
