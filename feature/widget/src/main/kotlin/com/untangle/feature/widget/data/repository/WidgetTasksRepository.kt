package com.untangle.feature.widget.data.repository

import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.common.time.logicalToday
import com.untangle.core.common.time.logicalTodayKey
import com.untangle.core.common.time.utcNowIsoMillis
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.model.TaskEntity
import com.untangle.core.database.retryOnError
import com.untangle.feature.widget.domain.model.CalendarDayTasks
import com.untangle.feature.widget.domain.model.STATUS_ACTIVE
import com.untangle.feature.widget.domain.model.STATUS_DONE
import com.untangle.feature.widget.domain.model.WidgetCompletion
import com.untangle.feature.widget.domain.model.WidgetTask
import com.untangle.feature.widget.domain.model.calendarDayRows
import com.untangle.feature.widget.domain.model.nextCalendarDayChange
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.transformLatest

/**
 * 위젯이 `tasks` 를 읽는 유일한 자리. 위젯은 이 표에 새 행을 만들지 않는다.
 * 싱글턴이다 — 알람 수신기가 부르는 [recalculateCalendarDay] 가 열린 Glance 세션의 흐름에 닿아야 한다.
 */
@Singleton
internal class WidgetTasksRepository internal constructor(
    private val taskDao: TaskDao,
    private val clock: Clock,
    private val crashReporter: CrashReporter,
) {

    // 생성자 파라미터가 internal 이라 함께 internal — Hilt 팩토리는 같은 모듈에서 생성된다.
    @Inject
    internal constructor(taskDao: TaskDao, crashReporter: CrashReporter) :
        this(taskDao, DeviceClock, crashReporter)

    private val recalculations = MutableSharedFlow<Unit>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    /**
     * `tasks` 가 바뀔 때마다 방출한다. 날짜 키는 구독 시점에 고정되지만 Room 의 무효화는 테이블
     * 단위라 어떤 `tasks` 쓰기에도 발화한다.
     *
     * 읽기에 상한을 두지 않는다 — 이 목록의 길이가 곧 헤더 숫자라, 잘라 읽으면 숫자가 상한에서
     * 멈춘다. 몇 줄을 그릴지는 화면이 정한다.
     */
    fun observe(): Flow<List<WidgetTask>> {
        val day = logicalTodayKey(clock)
        return taskDao.observeActiveParents(day)
            .retryOnError(crashReporter::recordException)
            .map { rows -> rows.toWidgetTasks() }
    }

    /**
     * 위젯을 그리기 직전의 한 번 읽기 — 날짜 키는 이 호출 시점의 논리적 오늘이다.
     * Glance 첫 프레임이라 retryOnError 를 붙이면 실패 때 첫 프레임이 영영 그려지지 않는다.
     */
    suspend fun load(): List<WidgetTask> {
        val day = logicalTodayKey(clock)
        return taskDao.observeActiveParents(day).first().toWidgetTasks()
    }

    /**
     * 캘린더 하루 위젯의 날짜와 목록. 할 일이 바뀔 때와, 쓰기가 없어도 [nextCalendarDayChange] 시각마다 다시
     * 방출한다 — 열려 있는 Glance 세션은 갱신 요청을 받아도 시계를 다시 읽지 않는다. 자정에는 날짜를 바꿔
     * 다시 구독하고, [recalculateCalendarDay] 마다 처음부터 다시 잰다.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeCalendarDay(): Flow<CalendarDayTasks> = recalculations.onStart { emit(Unit) }
        .flatMapLatest { days() }
        .flatMapLatest(::calendarDayOf)

    /**
     * 열린 흐름을 지금 시각으로 다시 잰다. `delay` 는 기기가 잠든 시간을 세지 않아, 깨어난 뒤에도 남은 시간을
     * 더 기다린다 — 잠들어도 제때 오는 알람·시간대 변경 수신이 부른다.
     */
    fun recalculateCalendarDay() {
        recalculations.tryEmit(Unit)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun calendarDayOf(day: LocalDate): Flow<CalendarDayTasks> =
        taskDao.observeActiveParents(day.toString())
            .retryOnError(crashReporter::recordException)
            .map { rows -> rows.toWidgetTasks() }
            .transformLatest { tasks ->
                while (true) {
                    val now = LocalDateTime.now(clock)
                    // 그날이 지났으면 방출하지 않는다 — 어제 행을 그리지 않고 [days] 가 다음 날로 바꾼다.
                    val next = tasks.nextCalendarDayChange(day, now) ?: break
                    emit(CalendarDayTasks(day, tasks.calendarDayRows(day, now)))
                    delayUntil(next)
                }
            }

    /** [load] 와 같은 첫 프레임용 한 번 읽기. */
    suspend fun loadCalendarDay(): CalendarDayTasks {
        val day = logicalToday(clock)
        return CalendarDayTasks(day, readCalendarDay(day).calendarDayRows(day, LocalDateTime.now(clock)))
    }

    /** 캘린더 하루 위젯을 다시 그려야 하는 다음 시각(에포크 밀리초). */
    suspend fun nextCalendarDayChangeMillis(): Long? {
        val day = logicalToday(clock)
        return readCalendarDay(day).nextCalendarDayChange(day, LocalDateTime.now(clock))
            ?.toFutureInstant()?.toEpochMilli()
    }

    private fun days(): Flow<LocalDate> = flow {
        while (true) {
            val day = logicalToday(clock)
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

    private suspend fun readCalendarDay(day: LocalDate): List<WidgetTask> =
        taskDao.observeActiveParents(day.toString()).first().toWidgetTasks()

    /** 상태를 원자적으로 바꾸고, 실제 전이됐을 때만 계측에 필요한 직전 행을 돌려준다. */
    suspend fun markDone(id: String): WidgetCompletion? {
        val now = utcNowIsoMillis()
        val day = logicalTodayKey(clock)
        return taskDao.transitionStatusOfPlannedParent(
            id = id,
            day = day,
            from = STATUS_ACTIVE,
            to = STATUS_DONE,
            completedAt = now,
            updatedAt = now,
        )?.toCompletion()
    }

    /** 보관함 위젯의 목록. 샘플은 쿼리가 뺀다. */
    fun observeInbox(): Flow<List<WidgetTask>> =
        taskDao.observeActiveUndatedParents()
            .retryOnError(crashReporter::recordException)
            .map { rows -> rows.toInboxTasks() }

    /** [load] 와 같은 이유로 retryOnError 를 붙이지 않는다. */
    suspend fun loadInbox(): List<WidgetTask> = taskDao.observeActiveUndatedParents().first().toInboxTasks()

    /** 보관함 위젯의 체크는 날짜 없는 할 일 전용 전이만 쓴다 — 그사이 날짜가 생긴 행은 바뀌지 않는다. */
    suspend fun markInboxDone(id: String): WidgetCompletion? {
        val now = utcNowIsoMillis()
        return taskDao.completeUndatedParent(id = id, completedAt = now, updatedAt = now)?.toCompletion()
    }
}

private fun TaskEntity.toCompletion() = WidgetCompletion(sizeAtCreation = estimatedMinutes, isSample = isSample)

private fun List<TaskEntity>.toWidgetTasks() = map { it.toWidgetTask() }

/** 날짜 없는 행에 남은 시각은 깨진 값이라 그리지 않는다 — 시작 시각은 배정일 위의 시각이다. */
private fun List<TaskEntity>.toInboxTasks() = map { it.toWidgetTask().copy(startTime = null) }

private fun TaskEntity.toWidgetTask() =
    WidgetTask(
        id = id,
        title = title,
        startTime = plannedTime?.toLocalTimeOrNull(),
        isSample = isSample,
        estimatedMinutes = estimatedMinutes,
    )

/** 시간대를 읽을 때마다 기기 설정을 따른다 — `Clock.systemDefaultZone()` 은 만든 시점의 시간대에 고정된다. */
internal object DeviceClock : Clock() {
    override fun getZone(): ZoneId = ZoneId.systemDefault()
    override fun withZone(zone: ZoneId): Clock = system(zone)
    override fun instant(): Instant = Instant.now()
}

/** 한 행의 깨진 값이 목록 전체를 못 그리게 두지 않는다. */
private fun String.toLocalTimeOrNull(): LocalTime? = runCatching { LocalTime.parse(this) }.getOrNull()
