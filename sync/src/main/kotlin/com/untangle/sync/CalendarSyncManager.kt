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
import com.untangle.sync.data.CalendarSyncAdapter
import com.untangle.sync.data.CalendarSyncResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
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
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CalendarSyncManager @Inject internal constructor(
    private val syncAdapter: CalendarSyncAdapter,
    private val calendarObserver: CalendarProviderObserver,
    private val commandQueue: CalendarCommandQueue,
    private val eventDao: EventDao,
    @ApplicationScope private val scope: CoroutineScope,
) {

    private val runLock = Mutex()
    private val requested = AtomicLong(0)
    private var covered = 0L
    private var lastResult = CalendarSyncResult.SKIPPED
    private var observeJob: Job? = null

    fun start() {
        ProcessLifecycleOwner.get().lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onStart(owner: LifecycleOwner) {
                    onForeground()
                    scope.launch { sync() }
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
        scope.launch(start = CoroutineStart.UNDISPATCHED) { commandQueue.commitAllNow() }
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
                sync()
            }
    }

    @OptIn(FlowPreview::class)
    private fun observeCalendarChanges(): Job = scope.launch {
        calendarObserver.observeChanges()
            .catch { if (it !is SecurityException) throw it }
            .debounce(CHANGE_DEBOUNCE_MS)
            .collect { sync() }
    }

    internal suspend fun sync(): CalendarSyncResult {
        val ticket = requested.incrementAndGet()
        return scope.async {
            runLock.withLock {
                if (covered >= ticket) return@withLock lastResult
                covered = requested.get()
                runCatchingCancellable { syncAdapter.sync(LocalDate.now(), ZoneId.systemDefault()) }
                    .getOrDefault(CalendarSyncResult.FAILED)
                    .also { lastResult = it }
            }
        }.await()
    }

    private companion object {
        const val CHANGE_DEBOUNCE_MS = 500L
    }
}
