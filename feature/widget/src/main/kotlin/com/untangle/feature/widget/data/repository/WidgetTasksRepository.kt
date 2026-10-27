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
import com.untangle.feature.widget.domain.model.blockMinutes
import com.untangle.feature.widget.domain.model.calendarDayRows
import com.untangle.feature.widget.domain.model.nextCalendarDayChange
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformLatest

/** 위젯이 `tasks` 를 읽는 유일한 자리. 위젯은 이 표에 새 행을 만들지 않는다. */
internal class WidgetTasksRepository internal constructor(
    private val taskDao: TaskDao,
    private val clock: Clock,
    private val crashReporter: CrashReporter,
) {

    // 생성자 파라미터가 internal 이라 함께 internal — Hilt 팩토리는 같은 모듈에서 생성된다.
    @Inject
    internal constructor(taskDao: TaskDao, crashReporter: CrashReporter) :
        this(taskDao, Clock.systemDefaultZone(), crashReporter)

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
     * 다시 구독한다.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeCalendarDay(): Flow<CalendarDayTasks> = days().flatMapLatest { day ->
        taskDao.observeActiveParentsWithSubtasks(day.toString())
            .retryOnError(crashReporter::recordException)
            .map { rows -> rows.toCalendarDayTasks() }
            .transformLatest { tasks ->
                while (true) {
                    val now = LocalDateTime.now(clock)
                    // 그날이 지났으면 방출하지 않는다 — 어제 행을 그리지 않고 [days] 가 다음 날로 바꾼다.
                    val next = tasks.nextCalendarDayChange(day, now) ?: break
                    emit(CalendarDayTasks(day, tasks.calendarDayRows(day, now)))
                    delayUntil(next)
                }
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
        taskDao.observeActiveParentsWithSubtasks(day.toString()).first().toCalendarDayTasks()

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
        )?.let { WidgetCompletion(sizeAtCreation = it.estimatedMinutes, isSample = it.isSample) }
    }
}

private fun List<TaskEntity>.toWidgetTasks() = map { it.toWidgetTask() }

private fun TaskEntity.toWidgetTask(subtaskMinutesSum: Int = 0) =
    WidgetTask(
        id = id,
        title = title,
        startTime = plannedTime?.toLocalTimeOrNull(),
        isSample = isSample,
        blockMinutes = blockMinutes(estimatedMinutes, subtaskMinutesSum),
    )

/** 부모가 앞, 자식이 뒤인 한 스트림을 부모 행으로 접는다. 하위 할 일은 위젯에 실리지 않는다. */
private fun List<TaskEntity>.toCalendarDayTasks(): List<WidgetTask> {
    val minutesByParent = filter { it.parentId != null }
        .groupBy { it.parentId }
        .mapValues { (_, subtasks) -> subtasks.sumOf { it.estimatedMinutes ?: 0 } }
    return filter { it.parentId == null }.map { it.toWidgetTask(minutesByParent[it.id] ?: 0) }
}

/** 한 행의 깨진 값이 목록 전체를 못 그리게 두지 않는다. */
private fun String.toLocalTimeOrNull(): LocalTime? = runCatching { LocalTime.parse(this) }.getOrNull()
