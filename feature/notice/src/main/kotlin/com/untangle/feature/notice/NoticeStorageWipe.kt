package com.untangle.feature.notice

import android.util.Log
import com.untangle.core.auth.TokenManager
import com.untangle.feature.notice.data.local.NoticeLocalStore
import java.util.concurrent.CancellationException
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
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
    private val reconciliationRequests = Channel<Unit>(Channel.CONFLATED)

    fun start() {
        if (!started.compareAndSet(false, true)) return
        scope.launch {
            combine(tokenManager.authState, tokenManager.sessionInstanceId) { authState, sessionInstanceId ->
                authState to sessionInstanceId
            }.distinctUntilChanged()
                .collect { reconciliationRequests.trySend(Unit) }
        }
        scope.launch {
            for (request in reconciliationRequests) reconcileUntilSuccessful()
        }
    }

    private suspend fun reconcileUntilSuccessful() {
        while (true) {
            try {
                noticeLocalStore.reconcileAccountState()
                return
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (throwable: Throwable) {
                Log.w(TAG, "notice storage reconciliation failed", throwable)
                delay(RETRY_DELAY_MILLIS)
            }
        }
    }

    private companion object {
        const val TAG = "UntangleNotice"
        const val RETRY_DELAY_MILLIS = 1_000L
    }
}
