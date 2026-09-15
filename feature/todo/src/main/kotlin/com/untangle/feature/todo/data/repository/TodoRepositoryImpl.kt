package com.untangle.feature.todo.data.repository

import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.common.time.logicalTodayKey
import com.untangle.core.common.time.toUtcIsoMillis
import com.untangle.core.common.time.utcNowIsoMillis
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.model.TaskEntity
import com.untangle.core.datastore.user.UserPreferencesDataSource
import com.untangle.feature.todo.data.mapper.toCode
import com.untangle.feature.todo.data.mapper.toDomain
import com.untangle.feature.todo.data.mapper.toRevisitEntry
import com.untangle.feature.todo.data.mapper.toSubtask
import com.untangle.feature.todo.domain.model.revisit.RevisitRecord
import com.untangle.feature.todo.domain.model.todo.Importance
import com.untangle.feature.todo.domain.model.todo.Subtask
import com.untangle.feature.todo.domain.model.todo.TaskStatus
import com.untangle.feature.todo.domain.model.todo.Todo
import com.untangle.feature.todo.domain.model.todo.isPastReminder
import com.untangle.feature.todo.domain.model.todo.toReminderInstant
import com.untangle.feature.todo.domain.repository.TodoRepository
import com.untangle.feature.todo.logTaskCreated
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID
import javax.inject.Inject

internal class TodoRepositoryImpl internal constructor(
    private val dao: TaskDao,
    private val userPreferences: UserPreferencesDataSource,
    private val analytics: AnalyticsHelper,
    private val clock: Clock,
) : TodoRepository {

    /** Hilt는 기본값 파라미터를 채우지 못한다 — 주입 진입점은 시계 없는 이 생성자다. */
    @Inject
    constructor(
        dao: TaskDao,
        userPreferences: UserPreferencesDataSource,
        analytics: AnalyticsHelper,
    ) : this(dao, userPreferences, analytics, Clock.systemDefaultZone())

    override fun observeHomeTasks(day: String): Flow<List<Todo>> =
        dao.observeHome(day).map { rows -> rows.map(TaskEntity::toDomain) }

    override fun observeSubtasks(): Flow<List<Subtask>> =
        dao.observeSubtasks().map { rows -> rows.map(TaskEntity::toSubtask) }

    override fun observeArchived(): Flow<List<Todo>> =
        dao.observeArchived().map { rows -> rows.map(TaskEntity::toDomain) }

    override suspend fun add(
        title: String,
        estimatedMinutes: Int?,
        parentId: String?,
        memo: String?,
    ): String {
        val id = UUID.randomUUID().toString()
        val now = utcNowIsoMillis()
        dao.upsert(
            TaskEntity(
                id = id,
                title = title,
                memo = memo,
                importance = Importance.LOW.toCode(),
                estimatedMinutes = estimatedMinutes,
                status = TaskStatus.ACTIVE.toCode(),
                parentId = parentId,
                // 하위작업도 오늘로 찍는다 — 홈 쿼리는 부모만 필터하지만, 배정 축이 빈 행
                // (planned_for = NULL)을 남기지 않기 위해서다.
                plannedFor = logicalTodayKey(),
                // UUID PK엔 삽입 순서가 없어 sort_order가 대신한다 — insert 전에 형제 gap 슬롯을 선점.
                sortOrder = dao.nextSortOrder(parentId),
                createdAt = now,
                updatedAt = now,
            ),
        )
        // upsert 뒤에 — 실패한 insert가 생성 이벤트를 남기면 안 된다.
        analytics.logTaskCreated(
            taskId = id,
            parentId = parentId,
            sizeAtCreation = estimatedMinutes,
            titleLength = title.length,
        )
        return id
    }

    override suspend fun updateDetails(
        id: String,
        title: String,
        memo: String?,
        estimatedMinutes: Int?,
    ) {
        val now = utcNowIsoMillis()
        dao.updateDetails(
            id = id,
            title = title,
            memo = memo,
            estimatedMinutes = estimatedMinutes,
            editedAt = now,
            updatedAt = now,
        )
    }

    override suspend fun updateTitle(id: String, title: String) {
        val now = utcNowIsoMillis()
        dao.updateTitle(id = id, title = title, editedAt = now, updatedAt = now)
    }

    override suspend fun setRemindAt(id: String, at: LocalTime?): Boolean {
        if (at != null && at.isPastReminder(clock)) return false
        dao.setRemindAt(id, at?.toReminderInstant(clock)?.toUtcIsoMillis(), utcNowIsoMillis())
        return true
    }

    override suspend fun setStatus(id: String, status: TaskStatus) =
        // 상태 전이는 콘텐츠 편집이 아니다 — updated_at만 갱신(edited_at 불변).
        dao.setStatus(id, status.toCode(), utcNowIsoMillis())

    override suspend fun restore(id: String) =
        dao.restore(id, plannedFor = logicalTodayKey(), updatedAt = utcNowIsoMillis())

    override suspend fun delete(id: String) {
        val now = utcNowIsoMillis()
        dao.softDelete(id, deletedAt = now, updatedAt = now)
    }

    override suspend fun lastDayRecord(today: String): RevisitRecord? {
        val lastDay = dao.lastRecordDay(today) ?: return null
        val rows = dao.getTasksPlannedFor(lastDay)
        if (rows.isEmpty()) return null
        // 값은 항상 'YYYY-MM-DD'지만 파싱 실패로 화면을 죽이지 않고 Skip으로 degrade한다.
        val day = runCatchingCancellable { LocalDate.parse(lastDay) }.getOrNull() ?: return null
        return RevisitRecord(day = day, entries = rows.map(TaskEntity::toRevisitEntry))
    }

    override suspend fun staleActive(today: String): List<Todo> {
        val parents = dao.getStaleActive(today)
        if (parents.isEmpty()) return emptyList()
        // suspend 하위 쿼리가 없어 flat 스트림을 `first()`로 스냅샷 떠 붙인다 — 하루 한 번 도는 경로다.
        val byParent = dao.observeSubtasks().first().groupBy(TaskEntity::parentId)
        return parents.map { parent ->
            parent.toDomain().copy(subtasks = byParent[parent.id].orEmpty().map(TaskEntity::toSubtask))
        }
    }

    override suspend fun archiveStaleActive(today: String) =
        dao.archiveStaleActive(today = today, updatedAt = utcNowIsoMillis())

    override fun observeLastRevisitDay(): Flow<String?> = userPreferences.lastRevisitDay

    override suspend fun setLastRevisitDay(day: String) = userPreferences.setLastRevisitDay(day)
}
