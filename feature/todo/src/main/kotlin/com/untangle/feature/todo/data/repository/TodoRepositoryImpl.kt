package com.untangle.feature.todo.data.repository

import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.common.time.logicalTodayKey
import com.untangle.core.common.time.toUtcIsoMillis
import com.untangle.core.common.time.utcNowIsoMillis
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.model.TaskEntity
import com.untangle.core.datastore.user.UserPreferencesDataSource
import com.untangle.feature.todo.data.mapper.toCode
import com.untangle.feature.todo.data.mapper.toDomain
import com.untangle.feature.todo.data.mapper.toSubtask
import com.untangle.feature.todo.domain.model.HomeCardState
import com.untangle.feature.todo.domain.model.HomeViewMode
import com.untangle.feature.todo.domain.model.NextOrigin
import com.untangle.feature.todo.domain.model.TaskStatus
import com.untangle.feature.todo.domain.model.Todo
import com.untangle.feature.todo.domain.repository.TodoRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.Clock
import java.time.Instant
import java.util.UUID
import javax.inject.Inject

/** `tasks.importance` 컬럼의 LOW wire 코드 — 신규 행은 항상 이 값으로 고정 insert된다. */
private const val IMPORTANCE_LOW = 3

internal class TodoRepositoryImpl internal constructor(
    private val dao: TaskDao,
    private val userPreferences: UserPreferencesDataSource,
    private val clock: Clock,
) : TodoRepository {

    /** Hilt는 기본값 파라미터를 채우지 못한다 — 주입 진입점은 시계 없는 이 생성자다. */
    @Inject
    constructor(
        dao: TaskDao,
        userPreferences: UserPreferencesDataSource,
    ) : this(dao, userPreferences, Clock.systemDefaultZone())

    /**
     * **알려진 한계**: 날짜는 호출 시점 1회 계산되어 반환한 [Flow]에 고정된다 — 앱을 켜 둔 채
     * 자정을 넘기면 다음 진입(구독 재생성)에야 반영된다. 살아 있는 시계를 흘리는 복잡도가 이득보다 커 허용.
     */
    override fun observeHomeTasks(): Flow<List<Todo>> =
        dao.observeHome(logicalTodayKey(clock)).map { rows ->
            val (parents, children) = rows.partition { it.parentId == null }
            val byParent = children.groupBy(TaskEntity::parentId)
            parents.map { parent ->
                parent.toDomain().copy(subtasks = byParent[parent.id].orEmpty().map(TaskEntity::toSubtask))
            }
        }

    override fun observeArchived(): Flow<List<Todo>> =
        dao.observeArchived().map { rows -> rows.map(TaskEntity::toDomain) }

    /**
     * 날짜 키를 여기서 찍는다 — `domain/`은 `core:common`을 의존하지 않으므로 논리적 오늘을
     * 아는 자리가 이 구현이다. [observeHomeTasks]와 같은 한계를 갖는다(구독 시점 1회 계산).
     */
    override fun observeHomeCardState(): Flow<HomeCardState> =
        userPreferences.homeCardState.map { stored -> stored.toDomain(logicalTodayKey(clock)) }

    override suspend fun setNowNext(
        nowActionId: String?,
        nextActionId: String?,
        nextOrigin: NextOrigin?,
        sentBackCounts: Map<String, Int>?,
    ) = userPreferences.setHomeNowNext(
        nowTaskId = nowActionId,
        nextTaskId = nextActionId,
        nextOrigin = nextOrigin?.toCode(),
        day = logicalTodayKey(clock),
        sentBackCounts = sentBackCounts?.toCode(),
    )

    override suspend fun setSentBackCounts(sentBackCounts: Map<String, Int>) =
        userPreferences.setHomeSentBackCounts(sentBackCounts.toCode())

    override suspend fun setViewMode(mode: HomeViewMode) =
        userPreferences.setHomeViewMode(mode.toCode(), logicalTodayKey(clock))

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
                // 부모가 서버에 없는데 자식만 올라가면 동기화가 실패한다 — 샘플 아래 행은 부모를 따른다.
                isSample = parentId?.let { dao.getTask(it)?.isSample } ?: false,
                // 하위작업도 오늘로 찍는다 — 홈 쿼리는 부모만 필터하지만, 배정 축이 빈 행
                // (planned_for = NULL)을 남기지 않기 위해서다.
                plannedFor = logicalTodayKey(),
                // UUID PK엔 삽입 순서가 없어 sort_order가 대신한다 — insert 전에 형제 gap 슬롯을 선점.
                sortOrder = dao.nextSortOrder(parentId),
                createdAt = now,
                updatedAt = now,
            ),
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

    override suspend fun setRemindAt(id: String, remindAt: Instant?): Boolean {
        if (remindAt != null && remindAt.isBefore(clock.instant())) return false
        dao.setRemindAt(id, remindAt?.toUtcIsoMillis(), utcNowIsoMillis())
        return true
    }

    override suspend fun setStatus(id: String, status: TaskStatus): String? {
        val now = utcNowIsoMillis()
        // 상태 전이는 콘텐츠 편집이 아니다 — updated_at만 갱신(edited_at 불변).
        dao.setStatus(
            id = id,
            status = status.toCode(),
            completedAt = if (status == TaskStatus.DONE) now else null,
            updatedAt = now,
        )
        if (status != TaskStatus.DONE) return null
        // 마지막 하위를 끝내면 부모도 같은 스탬프로 done 이다. 부모 행이면 대상이 없어 0 이다.
        val cascaded = dao.completeParentIfSubtasksDone(subtaskId = id, completedAt = now, updatedAt = now) > 0
        return if (cascaded) dao.parentIdOf(id) else null
    }

    override suspend fun restore(id: String): Boolean =
        dao.restore(id, plannedFor = logicalTodayKey(clock), updatedAt = utcNowIsoMillis()) == 1

    override suspend fun delete(id: String) {
        val now = utcNowIsoMillis()
        dao.softDeleteWithSubtasks(id, deletedAt = now, updatedAt = now)
    }

    override suspend fun getTodo(id: String): Todo? =
        dao.getTask(id)?.toDomain()?.copy(subtasks = dao.observeSubtasks(id).first().map(TaskEntity::toSubtask))

    override suspend fun lastDayTodos(): List<Todo> {
        val lastDay = dao.lastRecordDay(logicalTodayKey(clock)) ?: return emptyList()
        return dao.getTasksPlannedFor(lastDay).map(TaskEntity::toDomain)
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
        // 부모별 쿼리 N+1 — 하루 한 번 도는 경로라 비용을 허용한다.
        return parents.map { parent ->
            val subtasks = dao.observeSubtasks(parent.id).first().map(TaskEntity::toSubtask)
            parent.toDomain().copy(subtasks = subtasks)
        }
    }

    /** 1회 스냅샷으로 읽는다 — 계속 구독하면 [markRevisitShownToday]의 기록이 되먹임돼 회고 화면이 스스로 닫힌다. */
    override suspend fun wasRevisitShownToday(): Boolean =
        userPreferences.lastRevisitDay.first() == logicalTodayKey(clock)

    override suspend fun markRevisitShownToday() =
        userPreferences.setLastRevisitDay(logicalTodayKey(clock))
}
