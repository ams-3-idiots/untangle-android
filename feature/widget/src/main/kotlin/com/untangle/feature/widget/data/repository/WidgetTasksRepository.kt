package com.untangle.feature.widget.data.repository

import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.common.time.utcNowIsoMillis
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.retryOnError
import com.untangle.feature.widget.data.mapper.toCompletion
import com.untangle.feature.widget.data.mapper.toInboxTasks
import com.untangle.feature.widget.data.mapper.toWidgetTasks
import com.untangle.feature.widget.domain.model.STATUS_ACTIVE
import com.untangle.feature.widget.domain.model.STATUS_DONE
import com.untangle.feature.widget.domain.model.WidgetCompletion
import com.untangle.feature.widget.domain.model.WidgetTask
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** 위젯이 `tasks` 를 읽는 유일한 자리. 위젯은 이 표에 새 행을 만들지 않는다. 어느 날을 읽을지는 호출자가 정한다. */
internal class WidgetTasksRepository @Inject constructor(
    private val taskDao: TaskDao,
    private val crashReporter: CrashReporter,
) {

    /**
     * 그날의 행이 바뀔 때마다 방출한다. Room 의 무효화는 테이블 단위라 어떤 `tasks` 쓰기에도 발화한다.
     *
     * 읽기에 상한을 두지 않는다 — 이 목록의 길이가 곧 헤더 숫자라, 잘라 읽으면 숫자가 상한에서
     * 멈춘다. 몇 줄을 그릴지는 화면이 정한다.
     */
    fun observeDayPlan(day: LocalDate): Flow<List<WidgetTask>> =
        taskDao.observeActiveParents(day.toString())
            .retryOnError(crashReporter::recordException)
            .map { rows -> rows.toWidgetTasks() }

    /** 위젯을 그리기 직전의 한 번 읽기. Glance 첫 프레임이라 retryOnError 를 붙이면 실패 때 첫 프레임이 영영 그려지지 않는다. */
    suspend fun loadDayPlan(day: LocalDate): List<WidgetTask> =
        taskDao.observeActiveParents(day.toString()).first().toWidgetTasks()

    /**
     * 상태를 원자적으로 바꾸고, 실제 전이됐을 때만 계측에 필요한 직전 행을 돌려준다. [day] 는 그려 둔 날이 아니라
     * 누른 순간의 오늘이다 — 자정을 넘긴 낡은 화면이 어제 행을 바꾸지 않는다.
     */
    suspend fun markDayPlanTaskDone(id: String, day: LocalDate): WidgetCompletion? {
        val now = utcNowIsoMillis()
        return taskDao.transitionStatusOfPlannedParent(
            id = id,
            day = day.toString(),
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

    /** [loadDayPlan] 와 같은 이유로 retryOnError 를 붙이지 않는다. */
    suspend fun loadInbox(): List<WidgetTask> = taskDao.observeActiveUndatedParents().first().toInboxTasks()

    /** 보관함 위젯의 체크는 날짜 없는 할 일 전용 전이만 쓴다 — 그사이 날짜가 생긴 행은 바뀌지 않는다. */
    suspend fun markInboxTaskDone(id: String): WidgetCompletion? {
        val now = utcNowIsoMillis()
        return taskDao.completeUndatedParent(id = id, completedAt = now, updatedAt = now)?.toCompletion()
    }
}
