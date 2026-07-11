package com.untangle.feature.todo.data.repository

import com.untangle.core.common.model.Importance
import com.untangle.core.common.model.TaskStatus
import com.untangle.core.common.time.utcNowIsoMillis
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.model.TaskEntity
import com.untangle.feature.todo.data.mapper.toCode
import com.untangle.feature.todo.data.mapper.toDomain
import com.untangle.feature.todo.data.mapper.toSubtask
import com.untangle.feature.todo.domain.model.todo.Subtask
import com.untangle.feature.todo.domain.model.todo.Todo
import com.untangle.feature.todo.domain.repository.TodoRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject

/**
 * Local-only [TodoRepository] backed entirely by the Room [TaskDao] — todo is **offline-only**,
 * with Room as the single source of truth and no server sync (the demo remote/sync layer was
 * removed in #92). Runs on the mobile-agreed `tasks` schema (#95): UUID String ids, integer
 * importance codes, lowercase status strings, gap-ordered `sort_order` and soft deletes.
 *
 * The [TaskDao] is injected from the Hilt graph provided by core:database; this feature declares
 * `implementation(projects.core.database)` in its own build script per the
 * module-dependency-contract (features may depend on core:database directly, and only when
 * actually used).
 *
 * **Thin** (#108): each read just maps a single raw DAO stream through the `data/mapper/` ACL —
 * there is no `combine`/`groupBy` here. The active/done streams map their parent rows (with
 * `subtasks = emptyList()`), and [observeSubtasks] maps the flat child stream to [Subtask]s;
 * [com.untangle.feature.todo.domain.usecase.ObserveHomeTodosUseCase] joins children onto parents.
 * The write side still owns the #95 feature responsibilities: **UUID id generation**
 * ([UUID.randomUUID] on insert), **timestamp stamping** in the pinned UTC ISO-8601-ms format
 * (core:common [utcNowIsoMillis] — no local copy, #108), **`sort_order` slot claiming**
 * ([TaskDao.nextSortOrder]) and **soft delete** ([TaskDao.softDelete]). Domain↔column enum mapping
 * is the `data/mapper/TaskMapper.kt` ACL ([toCode]/[toDomain]/[toSubtask]).
 */
internal class TodoRepositoryImpl @Inject constructor(
    private val dao: TaskDao,
) : TodoRepository {

    // Active/done parents only — subtasks joined on in the use case; each parent maps with an
    // empty subtask list here (thin stream map, #108).
    override fun observeActiveTasks(): Flow<List<Todo>> =
        dao.observeActive().map { rows -> rows.map(TaskEntity::toDomain) }

    override fun observeDoneTasks(): Flow<List<Todo>> =
        dao.observeDone().map { rows -> rows.map(TaskEntity::toDomain) }

    // Flat child stream (all parents), each carrying its parentId for the use case's groupBy.
    override fun observeSubtasks(): Flow<List<Subtask>> =
        dao.observeSubtasks().map { rows -> rows.map(TaskEntity::toSubtask) }

    // 보관함 page (#99): a lean title-only list — maps each parent row through the same ACL.
    override fun observeArchived(): Flow<List<Todo>> =
        dao.observeArchived().map { rows -> rows.map(TaskEntity::toDomain) }

    override suspend fun add(
        title: String,
        importance: Importance,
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
                importance = importance.toCode(),
                estimatedMinutes = estimatedMinutes,
                status = TaskStatus.ACTIVE.toCode(),
                parentId = parentId,
                // Claim the next gap slot among the new row's siblings BEFORE the insert — with a
                // UUID PK, insertion order is carried by sort_order, not by the id.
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
        importance: Importance,
        estimatedMinutes: Int?,
    ) {
        // A user content edit: stamp BOTH edited_at (the AI "locked" marker) and updated_at.
        val now = utcNowIsoMillis()
        dao.updateDetails(
            id = id,
            title = title,
            memo = memo,
            importance = importance.toCode(),
            estimatedMinutes = estimatedMinutes,
            editedAt = now,
            updatedAt = now,
        )
    }

    override suspend fun setStatus(id: String, status: TaskStatus) =
        // A status flip is not a content edit: refresh updated_at only (edited_at untouched).
        dao.setStatus(id, status.toCode(), utcNowIsoMillis())

    override suspend fun delete(id: String) {
        // Soft delete (#95): stamp deleted_at (+ updated_at) — the row stays, reads filter it out.
        val now = utcNowIsoMillis()
        dao.softDelete(id, deletedAt = now, updatedAt = now)
    }
}
