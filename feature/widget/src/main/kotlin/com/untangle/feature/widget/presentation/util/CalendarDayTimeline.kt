package com.untangle.feature.widget.presentation.util

import com.untangle.core.common.time.logicalToday
import com.untangle.feature.widget.data.repository.WidgetTasksRepository
import com.untangle.feature.widget.domain.model.WidgetTask
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.transformLatest

/** 머리 날짜와 목록이 같은 날을 가리키게 한 값으로 싣는다. */
internal data class CalendarDayTasks(val day: LocalDate, val tasks: List<WidgetTask>)

/**
 * 캘린더 하루 위젯이 어느 날의 어느 행을 언제 그릴지 정한다.
 * 싱글턴이다 — 알람 수신기가 부르는 [recalculate] 가 열린 Glance 세션의 흐름에 닿아야 한다.
 */
@Singleton
internal class CalendarDayTimeline internal constructor(
    private val repository: WidgetTasksRepository,
    private val clock: Clock,
) {

    // 생성자 파라미터가 internal 이라 함께 internal — Hilt 팩토리는 같은 모듈에서 생성된다.
    @Inject
    internal constructor(repository: WidgetTasksRepository) : this(repository, DeviceClock)

    private val recalculations = MutableSharedFlow<Unit>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    fun today(): LocalDate = logicalToday(clock)

    /**
     * 할 일이 바뀔 때와, 쓰기가 없어도 [nextCalendarDayChange] 시각마다 다시 방출한다 — 열려 있는 Glance 세션은
     * 갱신 요청을 받아도 시계를 다시 읽지 않는다. 자정에는 날짜를 바꿔 다시 구독하고, [recalculate] 마다 처음부터
     * 다시 잰다.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observe(): Flow<CalendarDayTasks> = recalculations.onStart { emit(Unit) }
        .flatMapLatest { days() }
        .flatMapLatest(::dayOf)

    /**
     * 열린 흐름을 지금 시각으로 다시 잰다. `delay` 는 기기가 잠든 시간을 세지 않아, 깨어난 뒤에도 남은 시간을
     * 더 기다린다 — 잠들어도 제때 오는 알람·시간대 변경 수신이 부른다.
     */
    fun recalculate() {
        recalculations.tryEmit(Unit)
    }

    suspend fun load(): CalendarDayTasks {
        val day = today()
        return CalendarDayTasks(day, repository.loadDayPlan(day).calendarDayRows(day, LocalDateTime.now(clock)))
    }

    /** 캘린더 하루 위젯을 다시 그려야 하는 다음 시각(에포크 밀리초). */
    suspend fun nextChangeMillis(): Long? {
        val day = today()
        return repository.loadDayPlan(day).nextCalendarDayChange(day, LocalDateTime.now(clock))
            ?.toFutureInstant()?.toEpochMilli()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun dayOf(day: LocalDate): Flow<CalendarDayTasks> =
        repository.observeDayPlan(day).transformLatest { tasks ->
            while (true) {
                val now = LocalDateTime.now(clock)
                // 그날이 지났으면 방출하지 않는다 — 어제 행을 그리지 않고 [days] 가 다음 날로 바꾼다.
                val next = tasks.nextCalendarDayChange(day, now) ?: break
                emit(CalendarDayTasks(day, tasks.calendarDayRows(day, now)))
                delayUntil(next)
            }
        }

    private fun days(): Flow<LocalDate> = flow {
        while (true) {
            val day = today()
            emit(day)
            delayUntil(day.plusDays(1).atStartOfDay())
        }
    }.distinctUntilChanged()

    private suspend fun delayUntil(time: LocalDateTime) =
        delay(Duration.between(clock.instant(), time.toFutureInstant()).toMillis())

    /**
     * 서머타임이 끝나 같은 벽시계 시각이 두 번이면 지금 뒤의 쪽을 고른다 — 이미 지난 앞쪽을 고르면 알람이
     * 바로 울리고 같은 지난 시각을 다시 건다.
     */
    private fun LocalDateTime.toFutureInstant(): Instant {
        val zoned = atZone(clock.zone)
        return zoned.toInstant().takeIf { it.isAfter(clock.instant()) }
            ?: zoned.withLaterOffsetAtOverlap().toInstant()
    }
}

/** 샘플과 끝 시각이 지난 행을 빼고, 시작 시각 없는 행("언제든지")을 맨 위로 올린다. 나머지 순서는 읽기 그대로다. */
private fun List<WidgetTask>.calendarDayRows(day: LocalDate, now: LocalDateTime): List<WidgetTask> =
    filter { !it.isSample && it.endOn(day)?.isAfter(now) != false }.sortedBy { it.startTime != null }

/**
 * [calendarDayRows] 가 다음으로 바뀌는 시각 — 남은 행 가운데 가장 이른 끝 시각과 다음 자정 중 이른 쪽.
 * 시작 시각이 지나는 순간은 목록을 바꾸지 않아 계기가 아니다. [day] 가 이미 지났으면 null 이다.
 */
private fun List<WidgetTask>.nextCalendarDayChange(day: LocalDate, now: LocalDateTime): LocalDateTime? =
    (calendarDayRows(day, now).mapNotNull { it.endOn(day) } + day.plusDays(1).atStartOfDay())
        .filter { it.isAfter(now) }
        .minOrNull()

/** 시간대를 읽을 때마다 기기 설정을 따른다 — `Clock.systemDefaultZone()` 은 만든 시점의 시간대에 고정된다. */
internal object DeviceClock : Clock() {
    override fun getZone(): ZoneId = ZoneId.systemDefault()
    override fun withZone(zone: ZoneId): Clock = system(zone)
    override fun instant(): Instant = Instant.now()
}
