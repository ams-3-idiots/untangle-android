package com.untangle.feature.todo.data.repository

import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.common.model.Importance
import com.untangle.core.common.model.TaskStatus
import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.common.time.logicalTodayKey
import com.untangle.core.common.time.utcNowIsoMillis
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.model.TaskEntity
import com.untangle.core.datastore.user.UserPreferencesDataSource
import com.untangle.feature.todo.data.mapper.toCode
import com.untangle.feature.todo.data.mapper.toDomain
import com.untangle.feature.todo.data.mapper.toRevisitEntry
import com.untangle.feature.todo.data.mapper.toSubtask
import com.untangle.feature.todo.domain.model.revisit.RevisitRecord
import com.untangle.feature.todo.domain.model.todo.Subtask
import com.untangle.feature.todo.domain.model.todo.Todo
import com.untangle.feature.todo.domain.repository.TodoRepository
import com.untangle.feature.todo.logTaskCreated
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.util.UUID
import javax.inject.Inject

/**
 * Room [TaskDao] + 공유 prefs 기반의 local-only [TodoRepository] 구현 — 계층 배치·쓰기 계약의 정본은
 * feature/todo/CLAUDE.md, 동작은 TodoRepositoryImplTest가 고정한다.
 */
internal class TodoRepositoryImpl @Inject constructor(
    private val dao: TaskDao,
    private val userPreferences: UserPreferencesDataSource,
    private val analytics: AnalyticsHelper,
) : TodoRepository {

    override fun observeActiveTasks(day: String): Flow<List<Todo>> =
        dao.observeActive(day).map { rows -> rows.map(TaskEntity::toDomain) }

    override fun observeDoneTasks(day: String): Flow<List<Todo>> =
        dao.observeDone(day).map { rows -> rows.map(TaskEntity::toDomain) }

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
                // UUID PK라 삽입 순서는 sort_order가 담당 — insert 전에 형제 gap 슬롯을 선점한다.
                sortOrder = dao.nextSortOrder(parentId),
                createdAt = now,
                updatedAt = now,
            ),
        )
        // upsert 뒤에 — 실패한 insert가 생성 이벤트를 남기면 안 된다. 이 모듈의 두 생성 경로(추가
        // 시트 / 하위 작업 추가)가 여기로 모이므로 계측 지점도 하나다.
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

    override suspend fun setStatus(id: String, status: TaskStatus) =
        // 상태 전이는 콘텐츠 편집이 아니다 — updated_at만 갱신(edited_at 불변).
        dao.setStatus(id, status.toCode(), utcNowIsoMillis())

    override suspend fun restore(id: String) =
        // 상태 + 배정일을 함께 오늘로 — 근거는 인터페이스 KDoc.
        dao.restore(id, plannedFor = logicalTodayKey(), updatedAt = utcNowIsoMillis())

    override suspend fun delete(id: String) {
        val now = utcNowIsoMillis()
        dao.softDelete(id, deletedAt = now, updatedAt = now)
    }

    // ---- Revisit --------------------------------------------------------------------------------

    override suspend fun lastDayRecord(today: String): RevisitRecord? {
        val lastDay = dao.lastRecordDay(today) ?: return null
        val rows = dao.getTasksPlannedFor(lastDay)
        if (rows.isEmpty()) return null
        // 저장 포맷(String) → 도메인(LocalDate) 경계 — 값은 항상 'YYYY-MM-DD'지만, 파싱 실패로 화면을
        // 죽이지 않고 매퍼의 방어적 degrade와 같은 결로 Skip 처리한다.
        val day = runCatchingCancellable { LocalDate.parse(lastDay) }.getOrNull() ?: return null
        return RevisitRecord(day = day, entries = rows.map(TaskEntity::toRevisitEntry))
    }

    override suspend fun staleActive(today: String): List<Todo> {
        val parents = dao.getStaleActive(today)
        if (parents.isEmpty()) return emptyList()
        // 자식은 flat 스트림 한 번을 `first()`로 스냅샷 떠 groupBy로 붙인다 — suspend 하위 쿼리가
        // 없어서이기도 하고, 하루에 한 번(회고 CTA) 도는 경로라 부모마다 재조회할 이유도 없다.
        val byParent = dao.observeSubtasks().first().groupBy(TaskEntity::parentId)
        return parents.map { parent ->
            parent.toDomain().copy(subtasks = byParent[parent.id].orEmpty().map(TaskEntity::toSubtask))
        }
    }

    override suspend fun archiveStaleActive(today: String) =
        // 상태 변경이라 updated_at만(edited_at 불변). 오늘 배정분 제외는 DAO 쿼리 소관.
        dao.archiveStaleActive(today = today, updatedAt = utcNowIsoMillis())

    // 공유 user prefs(SSOT) 그대로 노출 — 이미 도메인 표현(String?)이고 datasource 타입은 `data/` 밖으로 새지 않는다.
    override fun observeUserName(): Flow<String?> = userPreferences.userName

    override fun observeLastRevisitDay(): Flow<String?> = userPreferences.lastRevisitDay

    override suspend fun setLastRevisitDay(day: String) = userPreferences.setLastRevisitDay(day)
}
