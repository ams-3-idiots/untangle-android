package com.untangle.feature.widget

import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.deeplink.WidgetKind
import com.untangle.feature.widget.data.local.WidgetPreferencesDataSource
import com.untangle.feature.widget.data.repository.WidgetTasksRepository
import com.untangle.feature.widget.presentation.WidgetSurface
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * 일반 `tasks` 변경은 Room 관찰로 갱신한다. 동작 콜백의 직접 갱신은 콜드 프로세스에서 관찰자보다
 * 먼저 결과를 보여 주기 위한 예외다. 논리적 하루 경계는 위젯 정보 XML의 주기 갱신이 받는다.
 *
 * 놓음·치움 이벤트는 개수를 세어 누적하지 않고 종류마다 수신기의 첫 부착·분리 신호로 보낸다 — 플랫폼은
 * "인스턴스 하나가 새로 추가됨"을 알리는 콜백을 주지 않고, 갱신 콜백은 추가·복원·주기 갱신에 모두 불린다.
 */
@Singleton
class TodayTasksWidgetUpdates internal constructor(
    private val tasks: WidgetTasksRepository,
    private val surface: WidgetSurface,
    private val analytics: AnalyticsHelper,
    private val preferences: WidgetPreferencesDataSource,
    private val scope: CoroutineScope,
) {

    // 생성자 파라미터가 internal 이라 함께 internal — Hilt 팩토리는 같은 모듈에서 생성된다.
    @Inject
    internal constructor(
        tasks: WidgetTasksRepository,
        surface: WidgetSurface,
        analytics: AnalyticsHelper,
        preferences: WidgetPreferencesDataSource,
    ) : this(tasks, surface, analytics, preferences, CoroutineScope(SupervisorJob() + Dispatchers.Default))

    private val observing = AtomicReference<Job?>(null)

    /**
     * 관찰을 켠다 — **컴포지션 루트가 부른다**. 할 일을 그리는 위젯이 하나도 없으면 켜지 않는다: 아무도
     * 보지 않는 갱신에 DB 구독을 쓰지 않는다. 루트가 정하는 것은 시작 시점뿐이고 그 판정은 여기가 한다.
     */
    fun start() {
        scope.launch { runCatchingCancellable { clearWidgetCountOnce() } }
        scope.launch { if (taskWidgetCount() > 0) observe() }
    }

    /**
     * 그 종류의 첫 위젯이 붙었다. 개수를 세지 않고 켠다 — 처음 붙는 위젯의 수신기는 이 신호 시점에
     * Glance 의 수신기 목록에 아직 없어 개수가 0으로 읽힐 수 있다.
     */
    internal fun onFirstAttached(kind: WidgetKind) {
        analytics.logWidgetPlaced(kind)
        if (kind.drawsTasks) observe()
    }

    /** 마지막 하나가 떨어질 때도 [onLastDetached] 앞에 먼저 불린다. */
    internal fun onDetached(kind: WidgetKind) = analytics.logWidgetRemoved(kind)

    /** 한 종류의 마지막 위젯이 떨어졌다 — 첫 부착과 마지막 분리는 종류마다 따로 오므로 합을 다시 센다. */
    internal fun onLastDetached() {
        scope.launch { if (taskWidgetCount() == 0) observing.getAndSet(null)?.cancel() }
    }

    private suspend fun taskWidgetCount(): Int =
        surface.attachedCounts().filterKeys { it.drawsTasks }.values.sum()

    private suspend fun clearWidgetCountOnce() {
        if (preferences.isWidgetCountCleared()) return
        analytics.clearWidgetCount()
        preferences.markWidgetCountCleared()
    }

    /** 두 번째 호출부터는 무시된다 — 중복 수집은 방출마다 갱신을 두 번 부른다. */
    private fun observe() {
        val job = scope.launch(start = CoroutineStart.LAZY) {
            tasks.observe().collect { surface.updateAll() }
        }
        if (observing.compareAndSet(null, job)) job.start() else job.cancel()
    }
}
