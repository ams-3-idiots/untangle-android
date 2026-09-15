package com.untangle.feature.todo.data.repository

import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.common.time.DAY_START_HOUR
import com.untangle.core.common.time.logicalToday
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
import com.untangle.feature.todo.domain.model.RevisitRecord
import com.untangle.feature.todo.domain.model.Subtask
import com.untangle.feature.todo.domain.model.TaskStatus
import com.untangle.feature.todo.domain.model.Todo
import com.untangle.feature.todo.domain.repository.TodoRepository
import com.untangle.feature.todo.logTaskCreated
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.Clock
import java.time.Instant
import java.time.LocalTime
import java.util.UUID
import javax.inject.Inject

/** `tasks.importance` 컬럼의 LOW wire 코드 — 신규 행은 항상 이 값으로 고정 insert된다. */
private const val IMPORTANCE_LOW = 3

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

    /**
     * **알려진 한계**: 날짜는 호출 시점 1회 계산되어 반환한 [Flow]에 고정된다 — 앱을 켜 둔 채 새벽
     * 4시를 넘기면 다음 진입(구독 재생성)에야 반영된다. 살아 있는 시계를 흘리는 복잡도가 이득보다 커 허용.
     */
    override fun observeHomeTasks(): Flow<List<Todo>> =
        dao.observeHome(logicalTodayKey(clock)).map { rows -> rows.map(TaskEntity::toDomain) }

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
                importance = IMPORTANCE_LOW,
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
        val instant = at?.toReminderInstant()
        if (instant != null && instant.isBefore(Instant.now(clock))) return false
        dao.setRemindAt(id, instant?.toUtcIsoMillis(), utcNowIsoMillis())
        return true
    }

    /**
     * 시트가 내보내는 벽시계 시각에 날짜를 붙인다. 홈은 `planned_for = 논리적 오늘`인 행만 보여 주므로
     * 배정일 = 논리적 오늘이고, 논리적 하루가 04시에 끊겨 그 앞 시각은 달력상 다음 날이다.
     */
    private fun LocalTime.toReminderInstant(): Instant {
        val logicalDay = logicalToday(clock)
        val date = if (hour < DAY_START_HOUR) logicalDay.plusDays(1) else logicalDay
        return date.atTime(this).atZone(clock.zone).toInstant()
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

    override suspend fun lastDayRecord(): RevisitRecord? {
        val lastDay = dao.lastRecordDay(logicalTodayKey(clock)) ?: return null
        val rows = dao.getTasksPlannedFor(lastDay)
        if (rows.isEmpty()) return null
        return RevisitRecord(entries = rows.map(TaskEntity::toRevisitEntry))
    }

    override suspend fun archiveStaleActive(): List<Todo> {
        val today = logicalTodayKey(clock)
        // 일괄 UPDATE는 어떤 행이 바뀌었는지 남기지 않고 DB엔 상태 이력도 없어, 보관 직전에 읽어 둔다.
        val archived = runCatchingCancellable { staleActive(today) }.getOrDefault(emptyList())
        dao.archiveStaleActive(today = today, updatedAt = utcNowIsoMillis())
        return archived
    }

    private suspend fun staleActive(today: String): List<Todo> {
        val parents = dao.getStaleActive(today)
        if (parents.isEmpty()) return emptyList()
        // suspend 하위 쿼리가 없어 flat 스트림을 `first()`로 스냅샷 떠 붙인다 — 하루 한 번 도는 경로다.
        val byParent = dao.observeSubtasks().first().groupBy(TaskEntity::parentId)
        return parents.map { parent ->
            parent.toDomain().copy(subtasks = byParent[parent.id].orEmpty().map(TaskEntity::toSubtask))
        }
    }

    /** 1회 스냅샷으로 읽는다 — 계속 구독하면 [markRevisitShownToday]의 기록이 되먹임돼 회고 화면이 스스로 닫힌다. */
    override suspend fun wasRevisitShownToday(): Boolean =
        userPreferences.lastRevisitDay.first() == logicalTodayKey(clock)

    override suspend fun markRevisitShownToday() =
        userPreferences.setLastRevisitDay(logicalTodayKey(clock))
}
