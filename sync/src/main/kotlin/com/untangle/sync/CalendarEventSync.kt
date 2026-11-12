package com.untangle.sync

import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.untangle.core.calendar.CalendarCommandQueue
import com.untangle.core.calendar.CalendarProviderObserver
import com.untangle.core.common.coroutines.ApplicationScope
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.database.dao.EventDao
import com.untangle.core.database.retryOnError
import com.untangle.sync.data.CalendarEventReconciler
import com.untangle.sync.data.CalendarReconcileResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CalendarEventSync @Inject internal constructor(
    private val reconciler: CalendarEventReconciler,
    private val calendarObserver: CalendarProviderObserver,
    private val commandQueue: CalendarCommandQueue,
    private val eventDao: EventDao,
    @ApplicationScope private val scope: CoroutineScope,
) {

    private val started = AtomicBoolean(false)
    private val runLock = Mutex()
    private val requested = AtomicLong(0)
    private var covered = 0L
    private var lastResult = CalendarReconcileResult.SKIPPED
    private var observeJob: Job? = null

    fun start() {
        if (!started.compareAndSet(false, true)) return
        ProcessLifecycleOwner.get().lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onStart(owner: LifecycleOwner) {
                    onForeground()
                    request()
                }

                override fun onStop(owner: LifecycleOwner) = onBackground()
            },
        )
        observeCalendarLink()
    }

    // 전면에 있는 동안 observeJob이 null이 아니다. 권한이 없어 관찰이 끝났어도 그대로 두어 연결이 바뀌면 다시 구독한다.
    @Synchronized
    internal fun onForeground() {
        observeJob?.cancel()
        observeJob = observeCalendarChanges()
    }

    @Synchronized
    internal fun onBackground() {
        observeJob?.cancel()
        observeJob = null
        // 메모리 부족·최근 앱 닫기로 죽기 전에 쓴다. 앞에서의 크래시로 잃는 명령 하나는 저장하지 않는다.
        scope.launch { commandQueue.commitAllNow() }
    }

    @Synchronized
    private fun resubscribeIfForeground() {
        if (observeJob != null) onForeground()
    }

    internal fun observeCalendarLink(): Job = scope.launch {
        eventDao.observeCalendarLink()
            .retryOnError {}
            .distinctUntilChanged()
            .drop(1)
            .collect {
                resubscribeIfForeground()
                reconcile()
            }
    }

    @OptIn(FlowPreview::class)
    private fun observeCalendarChanges(): Job = scope.launch {
        calendarObserver.observeChanges()
            // 권한이 없으면 관찰자 등록이 SecurityException을 던진다. 권한을 받은 뒤 연결이 바뀌거나 전면으로 돌아오면 다시 구독한다.
            .catch { if (it !is SecurityException) throw it }
            .debounce(CHANGE_DEBOUNCE_MS)
            .collect { reconcile() }
    }

    private fun request() {
        scope.launch { reconcile() }
    }

    /** 부른 쪽이 취소돼도 실행은 끝까지 간다. */
    internal suspend fun reconcile(): CalendarReconcileResult {
        val ticket = requested.incrementAndGet()
        return scope.async {
            runLock.withLock {
                if (covered >= ticket) return@withLock lastResult
                covered = requested.get()
                runCatchingCancellable { reconciler.reconcile(LocalDate.now(), ZoneId.systemDefault()) }
                    .getOrDefault(CalendarReconcileResult.FAILED)
                    .also { lastResult = it }
            }
        }.await()
    }

    private companion object {
        const val CHANGE_DEBOUNCE_MS = 500L
    }
}
