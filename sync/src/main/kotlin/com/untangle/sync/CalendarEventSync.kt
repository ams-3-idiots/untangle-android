package com.untangle.sync

import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.untangle.core.calendar.CalendarProviderObserver
import com.untangle.core.common.coroutines.ApplicationScope
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.database.dao.EventDao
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

/**
 * 일정 사본 표를 기기 캘린더에 맞추는 시작점. 사본 표에 쓰는 것은 이 맞추기와 세션 폐기 정리뿐이다.
 * 입구는 앱 시작·전면 복귀, 전면에서만 구독하는 변경 관찰, 연결 바뀜, AI 대화 요청 직전에 [reconcile]을 기다리는 사본 올리기다.
 */
@Singleton
class CalendarEventSync @Inject internal constructor(
    private val reconciler: CalendarEventReconciler,
    private val calendarObserver: CalendarProviderObserver,
    private val eventDao: EventDao,
    @ApplicationScope private val scope: CoroutineScope,
) {

    private val started = AtomicBoolean(false)
    private val runLock = Mutex()
    private val requested = AtomicLong(0)
    private var covered = 0L
    private var lastResult = CalendarReconcileResult.SKIPPED
    private var observeJob: Job? = null

    /** 컴포지션 루트가 부른다. 두 번째 호출부터는 무시된다. */
    fun start() {
        if (!started.compareAndSet(false, true)) return
        ProcessLifecycleOwner.get().lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onStart(owner: LifecycleOwner) {
                    observeJob = observeCalendarChanges()
                    request()
                }

                override fun onStop(owner: LifecycleOwner) {
                    observeJob?.cancel()
                    observeJob = null
                }
            },
        )
        observeCalendarLink()
    }

    /** 연동을 끄거나 캘린더를 바꾸면 바로 맞춘다. 첫 값은 앱 시작 신호가 맡는다. */
    internal fun observeCalendarLink(): Job =
        scope.launch { eventDao.observeCalendarLink().distinctUntilChanged().drop(1).collect { reconcile() } }

    @OptIn(FlowPreview::class)
    private fun observeCalendarChanges(): Job = scope.launch {
        calendarObserver.observeChanges()
            // 권한이 없으면 관찰자 등록이 SecurityException을 던진다. 권한을 받은 뒤 전면으로 돌아오면 다시 구독한다.
            .catch { if (it !is SecurityException) throw it }
            .debounce(CHANGE_DEBOUNCE_MS)
            .collect { reconcile() }
    }

    private fun request() {
        scope.launch { reconcile() }
    }

    /**
     * 한 번에 하나만 돈다. 도는 동안 온 요청은 버리지 않고 그 실행이 끝난 뒤 한 번 더 돌며, 기다린 요청끼리는 그 한 번을 함께 쓴다.
     * 버리면 실행이 회차를 읽은 뒤에 쓴 변경이 다음 신호까지 표에 들어오지 않는다.
     * 부른 쪽이 취소돼도 실행은 끝까지 간다.
     */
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
