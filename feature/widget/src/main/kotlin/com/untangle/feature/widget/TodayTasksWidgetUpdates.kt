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
 * `tasks` 변경을 관찰해 위젯을 갱신하는 한 지점. 쓰는 쪽은 갱신을 부르지 않는다 — Room 의 무효화는
 * 누가 썼는지와 무관하게 발화하므로 새 쓰기 경로가 생겨도 여기 배선할 것이 없다.
 *
 * 논리적 하루 경계는 이 경로가 받지 못한다. 날짜가 바뀌는 것은 행 변경이 아니라 Room 이 발화하지
 * 않는다 — 그 경계는 위젯 정보 XML 의 주기 갱신이 받는다.
 */
@Singleton
class TodayTasksWidgetUpdates internal constructor(
    private val tasks: WidgetTasksRepository,
    private val surface: WidgetSurface,
    private val scope: CoroutineScope,
) {

    // 생성자 파라미터가 internal 이라 함께 internal — Hilt 팩토리는 같은 모듈에서 생성된다.
    @Inject
    internal constructor(
        tasks: WidgetTasksRepository,
        surface: WidgetSurface,
    ) : this(tasks, surface, CoroutineScope(SupervisorJob() + Dispatchers.Default))

    private val observing = AtomicReference<Job?>(null)

    /**
     * 관찰을 켠다 — **컴포지션 루트가 부른다**. 붙어 있는 위젯이 하나도 없으면 켜지 않는다: 아무도
     * 보지 않는 갱신에 DB 구독을 쓰지 않는다. 루트가 정하는 것은 시작 시점뿐이고 그 판정은 여기가 한다.
     */
    fun start() {
        scope.launch { if (surface.attachedCount() > 0) observe() }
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
            tasks.observe().collect { surface.refreshAll() }
        }
        if (observing.compareAndSet(null, job)) job.start() else job.cancel()
    }
}

