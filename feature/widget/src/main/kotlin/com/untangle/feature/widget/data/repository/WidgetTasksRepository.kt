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
    fun observeDayPlan(day: LocalDate): Flow<List<WidgetTask>> =
        taskDao.observeActiveParents(day.toString())
            .retryOnError(crashReporter::recordException)
            .map { rows -> rows.toWidgetTasks() }

    fun observeInbox(): Flow<List<WidgetTask>> =
        taskDao.observeActiveUndatedParents()
            .retryOnError(crashReporter::recordException)
            .map { rows -> rows.toInboxTasks() }

    /** 위젯을 그리기 직전의 한 번 읽는데 사용된다. Glance 첫 프레임에서 retryOnError로 인한 버벅임을 해결하기 위해 사용된다. */
    suspend fun loadDayPlan(day: LocalDate): List<WidgetTask> =
        taskDao.observeActiveParents(day.toString()).first().toWidgetTasks()

    suspend fun loadInbox(): List<WidgetTask> = taskDao.observeActiveUndatedParents().first().toInboxTasks()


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

    suspend fun markInboxTaskDone(id: String): WidgetCompletion? {
        val now = utcNowIsoMillis()
        return taskDao.completeUndatedParent(id = id, completedAt = now, updatedAt = now)?.toCompletion()
    }
}
