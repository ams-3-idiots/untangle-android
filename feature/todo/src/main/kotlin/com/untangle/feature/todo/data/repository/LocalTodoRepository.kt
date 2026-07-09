package com.untangle.feature.todo.data.repository

import com.untangle.core.database.dao.TodoDao
import com.untangle.core.database.model.SubtaskProgress as SubtaskProgressEntity
import com.untangle.core.database.model.TodoEntity
import com.untangle.feature.todo.domain.model.todo.Importance
import com.untangle.feature.todo.domain.model.todo.Subtask
import com.untangle.feature.todo.domain.model.todo.SubtaskProgress
import com.untangle.feature.todo.domain.model.todo.TaskStatus
import com.untangle.feature.todo.domain.model.todo.Todo
import com.untangle.feature.todo.domain.model.todo.TodoHome
import com.untangle.feature.todo.domain.repository.TodoRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import javax.inject.Inject

/**
 * Local-only [TodoRepository] backed entirely by the Room [TodoDao] — todo is **offline-only**,
 * with Room as the single source of truth and no server sync (the demo remote/sync layer was
 * removed in #92).
 *
 * The [TodoDao] is injected from the Hilt graph provided by core:database; this feature declares
 * `implementation(projects.core.database)` in its own build script per the
 * module-dependency-contract (features may depend on core:database directly, and only when
 * actually used). The Entity↔domain mapping (ACL) lives here so `TodoEntity` never leaks past
 * `data/repository/`.
 *
 * [observeHome] `combine`s the DAO's three section streams (active/done/archived — all parents
 * only) with the subtask-progress aggregate **and the actual child rows** (`observeSubtasks()`,
 * §4-B follow-up), joining each parent to its roll-up and its id-ordered [Subtask] list by
 * `parentId`. Splitting into five Flows keeps the queries trivial (no @Relation graph) while the
 * join here builds the [Todo.subtaskProgress] + [Todo.nextStep] + [Todo.subtasks] the home card's
 * inline expand and the edit sheet need. (The DAO's parameterized `observeSubtasks(parentId)`
 * overload stays unconsumed for now — the edit sheet resolves its live target from this same home
 * stream via the screen state, so a second per-parent subscription would be redundant.)
 */
internal class LocalTodoRepository @Inject constructor(
    private val dao: TodoDao,
) : TodoRepository {

    override fun observeHome(): Flow<TodoHome> = combine(
        dao.observeActive(),
        dao.observeDone(),
        dao.observeArchived(),
        dao.observeSubtaskProgress(),
        dao.observeSubtasks(),
    ) { active, done, archived, progress, children ->
        val progressByParent: Map<Long, SubtaskProgressEntity> = progress.associateBy { it.parentId }
        // Child rows arrive (parentId, id)-ordered, so each group is already id-ordered (§5).
        val childrenByParent: Map<Long?, List<TodoEntity>> = children.groupBy { it.parentId }
        fun TodoEntity.joined(): Todo = toDomain(progressByParent[id], childrenByParent[id].orEmpty())
        TodoHome(
            active = active.map { it.joined() },
            done = done.map { it.joined() },
            archived = archived.map { it.joined() },
        )
    }

    override suspend fun add(
        title: String,
        importance: Importance,
        estimatedMinutes: Int?,
        parentId: Long?,
        memo: String?,
    ): Long =
        dao.upsert(
            TodoEntity(
                title = title,
                importance = importance.name,
                status = TaskStatus.ACTIVE.name,
                estimatedMinutes = estimatedMinutes,
                parentId = parentId,
                memo = memo,
            ),
        )

    override suspend fun updateDetails(
        id: Long,
        title: String,
        memo: String?,
        importance: Importance,
        estimatedMinutes: Int?,
    ) = dao.updateDetails(
        id = id,
        title = title,
        memo = memo,
        importance = importance.name,
        estimatedMinutes = estimatedMinutes,
    )

    override suspend fun setStatus(id: Long, status: TaskStatus) = dao.setStatus(id, status.name)

    override suspend fun delete(id: Long) = dao.deleteById(id)
}

/**
 * ACL mapping: Room persistence shape (+ its subtask aggregate + child rows) → pure domain value.
 * `importance` and `status` are stored as the enum `name`, so [Importance.valueOf]/
 * [TaskStatus.valueOf] restore them. Child entities collapse to the lean [Subtask]
 * (id/title/isDone) — the expanded list needs nothing more. Confined to `data/repository/` —
 * nothing above this layer references [TodoEntity].
 */
private fun TodoEntity.toDomain(progress: SubtaskProgressEntity?, children: List<TodoEntity>): Todo = Todo(
    id = id,
    title = title,
    importance = Importance.valueOf(importance),
    status = TaskStatus.valueOf(status),
    estimatedMinutes = estimatedMinutes,
    memo = memo,
    raw = raw,
    subtaskProgress = progress?.let { SubtaskProgress(done = it.doneCount, total = it.totalCount) },
    nextStep = progress?.nextTitle,
    subtasks = children.map { child ->
        Subtask(
            id = child.id,
            title = child.title,
            isDone = TaskStatus.valueOf(child.status) == TaskStatus.DONE,
        )
    },
)
