package com.untangle.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.untangle.core.auth.AuthState
import com.untangle.core.auth.TokenManager
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.common.time.utcNowIsoMillis
import com.untangle.core.database.TaskFlushResult
import com.untangle.core.database.TaskFlusher
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.dao.TaskSyncStateDao
import com.untangle.sync.data.SyncRunResult
import com.untangle.sync.data.TaskSyncEngine
import com.untangle.sync.data.local.SyncPreferencesDataSource
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration

/**
 * 동기화 실행의 시작점. 이 모듈에서 밖으로 나가는 유일한 심볼이고, 컴포지션 루트가 필요한 것은
 * [start] 하나다 — 무엇을 어떤 순서로 보내는지는 전부 이 모듈 안에 있다. 피처는 [TaskFlusher]로만 닿는다.
 */
@Singleton
class TaskSync internal constructor(
    private val engine: TaskSyncEngine,
    private val taskDao: TaskDao,
    private val tokenManager: TokenManager,
    private val prefs: SyncPreferencesDataSource,
    private val syncStateDao: TaskSyncStateDao,
    private val context: Context,
    private val scope: CoroutineScope,
) {

    // 생성자 파라미터가 internal 이라 함께 internal — Hilt 팩토리는 같은 모듈에서 생성된다.
    @Inject
    internal constructor(
        engine: TaskSyncEngine,
        taskDao: TaskDao,
        tokenManager: TokenManager,
        prefs: SyncPreferencesDataSource,
        syncStateDao: TaskSyncStateDao,
        @ApplicationContext context: Context,
    ) : this(
        engine = engine,
        taskDao = taskDao,
        tokenManager = tokenManager,
        prefs = prefs,
        syncStateDao = syncStateDao,
        context = context,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    )

    private val started = AtomicBoolean(false)
    private val runLock = Mutex()

    @Volatile
    private var inForeground = false

    /**
     * 네 신호(앱 시작 · 포그라운드 복귀 · 활성 10분 · 재연결)를 켠다 — **컴포지션 루트가 부른다**.
     * 두 번째 호출부터는 무시된다.
     *
     * 앱 시작과 포그라운드 복귀는 프로세스 생명주기의 같은 콜백이 답한다. 첫 전면 진입이 곧 앱
     * 시작이다. 그 자리는 인증 하이드레이션이 끝났다는 보장이 없어 실행 쪽이 판정을 기다린다.
     */
    fun start() {
        if (!started.compareAndSet(false, true)) return
        ProcessLifecycleOwner.get().lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onStart(owner: LifecycleOwner) {
                    inForeground = true
                    request()
                }

                override fun onStop(owner: LifecycleOwner) {
                    inForeground = false
                }
            },
        )
        observeReconnection()
        scope.launch {
            while (isActive) {
                delay(PERIOD_MS)
                // 배경에서는 돌지 않는다 — 계약이 정한 주기는 "활성 상태에서" 10분이다.
                if (inForeground) request()
            }
        }
    }

    /**
     * 오프라인에서 쌓인 변경을 다음 주기까지 기다리게 하지 않는다. 이 신호도 같은 락을 지난다.
     */
    private fun observeReconnection() {
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return
        manager.registerDefaultNetworkCallback(
            object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    request()
                }
            },
        )
    }

    /** 실행은 메인 스레드 밖에서 돈다 — 신호가 오는 자리는 전부 메인이다. */
    private fun request() {
        scope.launch { runIfIdle() }
    }

    /**
     * 이미 실행 중이면 새 실행을 만들지 않고 그 신호를 버린다. 큐에 쌓을 이유가 없다 — 실행 하나가
     * 끝나면 그 시점의 미전송 행이 이미 전부 대상이 된다. 겹친 두 실행이 같은 행을 동시에 보내면
     * 하나가 다른 하나의 revision 을 낡게 만들어 412 를 자기 자신에게 낸다.
     */
    internal suspend fun runIfIdle() {
        if (!runLock.tryLock()) return
        try {
            runOnce()
        } finally {
            runLock.unlock()
        }
    }

    /**
     * 네 신호와 달리 버려지지 않는다 — 진행 중인 실행이 방금 쓴 행을 이미 읽고 지나갔을 수 있어, 그 실행이
     * 끝나기를 기다린 뒤 미전송이 남았으면 한 번 더 올린다. 부른 쪽이 예산을 넘기거나 취소돼도 이 스코프의
     * 실행은 끝까지 간다.
     */
    internal suspend fun flushPending(budget: Duration): TaskFlushResult {
        val pending = runCatchingCancellable { taskDao.getPendingSync(1).isNotEmpty() }
            .getOrElse { return TaskFlushResult.FAILED }
        if (!pending) return TaskFlushResult.NONE
        if (!isOnline()) return TaskFlushResult.OFFLINE
        val flush = scope.async {
            runCatchingCancellable { runLock.withLock { uploadPending() } }.getOrDefault(TaskFlushResult.FAILED)
        }
        return withTimeoutOrNull(budget) { flush.await() } ?: TaskFlushResult.TIMEOUT
    }

    private fun isOnline(): Boolean =
        context.getSystemService(ConnectivityManager::class.java)?.activeNetwork != null

    private suspend fun uploadPending(): TaskFlushResult {
        if (taskDao.getPendingSync(1).isEmpty()) return TaskFlushResult.FLUSHED
        // 계정 표식은 전체 실행만 옮긴다. 표식이 다른 채 올리기만 하면 flush 마다 상태를 비우고 전부 다시 보낸다.
        val lastAccount = prefs.lastSyncedAccountId.first()
        val result = if (lastAccount != null && lastAccount != tokenManager.userId.value) {
            runOnce()
        } else {
            runAsAccount { engine.runUploadOnly() }?.second
        }
        return when {
            result !is SyncRunResult.Completed -> TaskFlushResult.FAILED
            taskDao.getPendingSync(1).isEmpty() -> TaskFlushResult.FLUSHED
            else -> TaskFlushResult.PARTIAL
        }
    }

    private suspend fun runOnce(): SyncRunResult? {
        val (accountId, result) = runAsAccount { engine.runOnce() } ?: return null
        if (result is SyncRunResult.Completed) {
            prefs.markTaskSyncSuccess(accountId, utcNowIsoMillis())
        }
        return result
    }

    /** 인증되지 않았거나 실행 도중 계정이 바뀌었으면 null 이다. */
    private suspend fun runAsAccount(run: suspend () -> SyncRunResult): Pair<String, SyncRunResult>? {
        // 콜드 스타트의 첫 전면 진입은 하이드레이션(DataStore 읽기)이 끝나기 전에 온다. 그 빈
        // 상태를 로그아웃으로 읽고 돌아가면 앱 시작 신호가 통째로 사라지므로 판정을 기다린다.
        if (tokenManager.authState.first { it != AuthState.Loading } != AuthState.Authenticated) return null
        val accountId = tokenManager.userId.value ?: return null

        // 이전 계정의 revision 을 새 계정에 보내면 그 행은 영영 올라가지 못한다. 할 일 행은
        // 지우지 않는다 — 지우는 것은 세션 폐기의 등록된 삭제다.
        val lastAccount = prefs.lastSyncedAccountId.first()
        if (lastAccount != null && lastAccount != accountId) syncStateDao.deleteAll()

        val result = run()

        // 요청을 보낸 계정과 결과를 적는 계정이 같아야 한다. 도중에 바뀌었으면 이번 실행의
        // revision 은 전부 이전 계정 것이므로 성공으로 적지 않고 상태를 비워 다음 실행이 처음부터
        // 올리게 한다.
        if (tokenManager.userId.value != accountId) {
            syncStateDao.deleteAll()
            return null
        }
        return accountId to result
    }

    private companion object {
        const val PERIOD_MS = 10 * 60 * 1000L
    }
}
