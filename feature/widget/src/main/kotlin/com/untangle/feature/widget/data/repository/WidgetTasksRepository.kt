package com.untangle.feature.widget.data.repository

import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.common.time.logicalTodayKey
import com.untangle.core.common.time.utcNowIsoMillis
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.model.TaskEntity
import com.untangle.core.database.retryOnError
import com.untangle.feature.widget.domain.model.STATUS_ACTIVE
import com.untangle.feature.widget.domain.model.STATUS_DONE
import com.untangle.feature.widget.domain.model.WidgetCompletion
import com.untangle.feature.widget.domain.model.WidgetTask
import java.time.Clock
import java.time.LocalTime
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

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
    )

/** 한 행의 깨진 값이 목록 전체를 못 그리게 두지 않는다. */
private fun String.toLocalTimeOrNull(): LocalTime? = runCatching { LocalTime.parse(this) }.getOrNull()
