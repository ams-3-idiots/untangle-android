package com.untangle.feature.widget

import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.feature.widget.data.repository.WidgetTasksRepository
import com.untangle.feature.widget.domain.model.WidgetKind
import com.untangle.feature.widget.presentation.WidgetSurface
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import com.untangle.feature.widget.presentation.todayplan.TodayPlanRefreshAlarm
import com.untangle.feature.widget.presentation.util.TodayPlanTimeline

/**
 * 할 일을 그리는 위젯([WidgetKind.drawsTasks])을 `tasks` 쓰기마다 모두 다시 그린다. 세션이 열린 위젯은
 * 스스로 관찰하므로, 이 관찰자가 맡는 것은 세션이 닫힌 위젯이다. 논리적 하루 경계는 위젯 정보 XML의 주기
 * 갱신이 받는다.
 *
 * 캘린더 하루 위젯은 쓰기가 없어도 끝 시각이 지나면 목록이 바뀐다 — 그 시각에 [TodayPlanRefreshAlarm]
 * 을 건다. 할 일이 바뀔 때·알람이 울릴 때·그 위젯이 붙고 떨어질 때 다시 정하고, 그 위젯이 없으면 걸지 않는다.
 *
 * 위젯 생성·삭제 이벤트는 개수를 세어 누적하지 않고 종류마다 수신기의 첫 부착·분리 신호로 보낸다 — 플랫폼은
 * "인스턴스 하나가 새로 추가됨"을 알리는 콜백을 주지 않고, 갱신 콜백은 추가·복원·주기 갱신에 모두 불린다.
 */
@Singleton
class WidgetUpdates internal constructor(
    private val tasks: WidgetTasksRepository,
    private val timeline: TodayPlanTimeline,
    private val surface: WidgetSurface,
    private val analytics: AnalyticsHelper,
    private val todayPlanRefresh: TodayPlanRefreshAlarm,
    private val scope: CoroutineScope,
) {

    // 생성자 파라미터가 internal 이라 함께 internal — Hilt 팩토리는 같은 모듈에서 생성된다.
    @Inject
    internal constructor(
        tasks: WidgetTasksRepository,
        timeline: TodayPlanTimeline,
        surface: WidgetSurface,
        analytics: AnalyticsHelper,
        todayPlanRefresh: TodayPlanRefreshAlarm,
    ) : this(
        tasks, timeline, surface, analytics, todayPlanRefresh,
        CoroutineScope(SupervisorJob() + Dispatchers.Default),
    )

    private val lock = Any()
    private var observing: Job? = null
    private var attachments = 0

    /**
     * 관찰을 켠다 — **컴포지션 루트가 부른다**. 할 일을 그리는 위젯이 하나도 없으면 켜지 않는다: 아무도
     * 보지 않는 갱신에 DB 구독을 쓰지 않는다. 루트가 정하는 것은 시작 시점뿐이고 그 판정은 여기가 한다.
     */
    fun start() {
        // 업데이트 전에 남은 값을 비운다 — 같은 값을 다시 설정해도 바뀌는 것이 없어 실행마다 부른다.
        analytics.clearWidgetCount()
        scope.launch { if (taskWidgetCount() > 0) observe() }
        scope.launch { runCatchingCancellable { surface.publishPreviews() } }
    }

    /**
     * 그 종류의 첫 위젯이 붙었다. 개수를 세지 않고 켠다 — 처음 붙는 위젯의 수신기는 이 신호 시점에
     * Glance 의 수신기 목록에 아직 없어 개수가 0으로 읽힐 수 있다.
     */
    internal fun onFirstAttached(kind: WidgetKind) {
        analytics.logWidgetPlaced(kind)
        if (!kind.drawsTasks) return
        synchronized(lock) {
            attachments++
            observe()
        }
    }

    /** 마지막 하나가 떨어질 때도 [onLastDetached] 앞에 먼저 불린다. */
    internal fun onDetached(kind: WidgetKind) = analytics.logWidgetRemoved(kind)

    /**
     * 한 종류의 마지막 위젯이 떨어졌다 — 첫 부착과 마지막 분리는 종류마다 따로 오므로 합을 다시 센다.
     * 세는 사이에 붙은 위젯은 아직 0으로 읽힐 수 있어, 그 사이 첫 부착이 있었으면 끄지 않는다.
     */
    internal fun onLastDetached(kind: WidgetKind) {
        analytics.logWidgetLastRemoved(kind)
        val seen = synchronized(lock) { attachments }
        scope.launch {
            if (taskWidgetCount() > 0) return@launch
            synchronized(lock) {
                if (attachments != seen) return@launch
                observing?.cancel()
                observing = null
            }
        }
    }

    /** 캘린더 하루 위젯이 붙거나 떨어지거나 시스템이 갱신을 요청했거나 정확 알람 권한이 바뀌었다. */
    internal fun onTodayPlanWidgetsChanged(): Job = scope.launch { rescheduleTodayPlan() }

    /** 끝 시각 알람이 울렸거나 시간대가 바뀌었다 — 할 일 쓰기가 없어 Room 관찰은 방출하지 않는다. */
    internal fun onTodayPlanRefresh(): Job = scope.launch {
        timeline.recalculate()
        runCatchingCancellable { surface.updateAll() }
        rescheduleTodayPlan()
    }

    /** 읽기가 실패해도 관찰을 끝내지 않는다 — 다음 할 일 쓰기나 주기 갱신이 다시 정한다. */
    private suspend fun rescheduleTodayPlan() {
        runCatchingCancellable {
            val next = if (todayPlanRefresh.isWidgetPlaced()) timeline.nextChangeMillis() else null
            if (next != null) todayPlanRefresh.schedule(next) else todayPlanRefresh.cancel()
        }
    }

    private suspend fun taskWidgetCount(): Int =
        surface.attachedCounts().filterKeys { it.drawsTasks }.values.sum()

    /** 두 번째 호출부터는 무시된다 — 중복 수집은 방출마다 갱신을 두 번 부른다. */
    private fun observe() = synchronized(lock) {
        if (observing == null) {
            observing = scope.launch {
                // 보관함 위젯도 이 방출로 다시 그려진다 — Room 은 표 단위로 무효화해 날짜 없는 행만 바뀌어도
                // 같은 목록을 다시 방출한다. 같은 값을 거르면 보관함 쓰기가 닫힌 보관함 위젯에 닿지 않는다.
                tasks.observeDayPlan(timeline.today()).collect {
                    surface.updateAll()
                    rescheduleTodayPlan()
                }
            }
        }
    }
}
