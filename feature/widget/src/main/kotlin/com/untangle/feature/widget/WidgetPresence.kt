package com.untangle.feature.widget

import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.feature.widget.presentation.WidgetSurface
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 보유 수 사용자 속성과 그 변화 이벤트를 소유한다.
 *
 * 추가·삭제 콜백으로 개수를 **누적하지 않는다** — 플랫폼이 "인스턴스 하나가 새로 추가됨"을 정확히
 * 알려주는 콜백을 주지 않고, 갱신 콜백은 추가와 복원과 주기 갱신에 모두 불린다. 그것으로 세면 보유
 * 수가 실제보다 커지고 기기 복원이나 재설치 뒤에 그 오차가 영구히 남는다. 그때그때 실제 개수를 읽어
 * 덮어쓰면 콜백을 몇 번 놓쳐도 다음 갱신에서 스스로 맞춰진다.
 */
@Singleton
internal class WidgetPresence internal constructor(
    private val surface: WidgetSurface,
    private val analytics: AnalyticsHelper,
    private val scope: CoroutineScope,
) {

    private val syncMutex = Mutex()
    private val queueLock = Any()
    private var reportTail: Job? = null

    // 생성자 파라미터가 internal 이라 함께 internal — Hilt 팩토리는 같은 모듈에서 생성된다.
    @Inject
    internal constructor(
        surface: WidgetSurface,
        analytics: AnalyticsHelper,
    ) : this(surface, analytics, CoroutineScope(SupervisorJob() + Dispatchers.Default))

    /** 실제 개수를 읽어 덮어쓰기만 한다 — 변화 이벤트는 남기지 않는다. */
    suspend fun sync(): Int = syncMutex.withLock { syncNow() }

    fun syncAsync(onDone: () -> Unit) {
        enqueueReport(event = null, onDone = onDone)
    }

    fun reportFirstAttachedAsync(onDone: () -> Unit) {
        enqueueReport(event = PresenceEvent.Placed, onDone = onDone)
    }

    fun reportDetachedAsync(onDone: () -> Unit) {
        enqueueReport(event = PresenceEvent.Removed, onDone = onDone)
    }

    private fun enqueueReport(event: PresenceEvent?, onDone: () -> Unit) {
        val report = synchronized(queueLock) {
            val previous = reportTail
            scope.launch(start = CoroutineStart.LAZY) {
                previous?.join()
                syncMutex.withLock {
                    val count = syncNow()
                    when (event) {
                        PresenceEvent.Placed -> analytics.logWidgetPlaced(count)
                        PresenceEvent.Removed -> analytics.logWidgetRemoved(count)
                        null -> Unit
                    }
                }
            }
                .also { reportTail = it }
        }
        report.invokeOnCompletion { onDone() }
        report.start()
    }

    private suspend fun syncNow(): Int = surface.attachedCount().also { analytics.setWidgetCount(it) }

    private enum class PresenceEvent { Placed, Removed }
}
