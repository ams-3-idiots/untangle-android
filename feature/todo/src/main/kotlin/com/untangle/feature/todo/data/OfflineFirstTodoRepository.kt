package com.untangle.feature.todo.data

import com.untangle.core.database.dao.TodoDao
import com.untangle.core.database.model.TodoEntity
import com.untangle.feature.todo.domain.Priority
import com.untangle.feature.todo.domain.Todo
import com.untangle.feature.todo.domain.TodoRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

/**
 * Offline-first [TodoRepository] backed by the Room [TodoDao] (single source of truth).
 *
 * The [TodoDao] is injected from the Hilt graph provided by core:database; this feature
 * declares `implementation(projects.core.database)` in its own build script per the
 * module-dependency-contract (features may depend on core:database directly, and only
 * when actually used). The Entity<->domain mapping (ACL) lives here so `TodoEntity`
 * never leaks past `data/`.
 */
internal class OfflineFirstTodoRepository @Inject constructor(
    private val dao: TodoDao,
) : TodoRepository {

    override fun observeTodos(): Flow<List<Todo>> =
        dao.observeAll().map { entities -> entities.map(TodoEntity::toDomain) }

    override suspend fun toggleDone(id: Long, done: Boolean) = dao.setDone(id, done)

    override suspend fun delete(id: Long) = dao.deleteById(id)
}

/**
 * ACL mapping: Room persistence shape -> pure domain value. `priority` is stored as the
 * [Priority] enum name ("P1".."P4"), so [Priority.valueOf] restores it. Confined to
 * `data/` — nothing above this layer references [TodoEntity].
 */
private fun TodoEntity.toDomain(): Todo = Todo(
    id = id,
    title = title,
    priority = Priority.valueOf(priority),
    done = done,
)
