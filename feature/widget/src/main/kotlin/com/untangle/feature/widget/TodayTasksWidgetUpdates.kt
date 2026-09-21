package com.untangle.feature.widget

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
 */
@Singleton
class TodayTasksWidgetUpdates internal constructor(
    private val tasks: WidgetTasksRepository,
    private val surface: WidgetSurface,
    private val presence: WidgetPresence,
    private val scope: CoroutineScope,
) {

    // 생성자 파라미터가 internal 이라 함께 internal — Hilt 팩토리는 같은 모듈에서 생성된다.
    @Inject
    internal constructor(
        tasks: WidgetTasksRepository,
        surface: WidgetSurface,
        presence: WidgetPresence,
    ) : this(tasks, surface, presence, CoroutineScope(SupervisorJob() + Dispatchers.Default))

    private val observing = AtomicReference<Job?>(null)

    /**
     * 관찰을 켠다 — **컴포지션 루트가 부른다**. 붙어 있는 위젯이 하나도 없으면 켜지 않는다: 아무도
     * 보지 않는 갱신에 DB 구독을 쓰지 않는다. 루트가 정하는 것은 시작 시점뿐이고 그 판정은 여기가 한다.
     *
     * 앱이 시작할 때 보유 수 사용자 속성도 여기서 함께 맞춘다 — 같은 개수를 두 번 읽지 않는다.
     */
    fun start() {
        scope.launch { if (presence.sync() > 0) observe() }
    }

    /** 첫 위젯이 붙었다 — 그 전까지는 [start] 가 관찰을 켜지 않았다. */
    internal fun onFirstAttached() = observe()

    /** 마지막 위젯이 떨어졌다 — 볼 사람이 없으므로 구독을 놓는다. */
    internal fun onLastDetached() {
        observing.getAndSet(null)?.cancel()
    }

    /** 두 번째 호출부터는 무시된다 — 중복 수집은 방출마다 갱신을 두 번 부른다. */
    private fun observe() {
        val job = scope.launch(start = CoroutineStart.LAZY) {
            tasks.observe().collect { surface.updateAll() }
        }
        if (observing.compareAndSet(null, job)) job.start() else job.cancel()
    }
}
