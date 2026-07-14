package com.untangle.feature.todo

import com.untangle.core.common.model.Importance
import com.untangle.core.common.model.TaskStatus
import com.untangle.core.database.model.TaskEntity
import com.untangle.feature.todo.domain.model.todo.Subtask
import com.untangle.feature.todo.domain.model.todo.Todo
import com.untangle.feature.todo.presentation.TodoContract

/**
 * Shared builders for the feature:todo unit tests. Test sources live in the **same Gradle module**
 * and the **matching packages**, so these helpers can construct the slice's `internal` domain / MVI
 * types (Todo/Subtask/State) directly. Every required constructor param is filled with a valid,
 * schema-plausible default (UUID-shaped ids, canonical lowercase status, 24-char ISO-8601-ms
 * timestamps) so a test only overrides the field it exercises.
 *
 * Marked `internal` because they return `internal` types (a public helper exposing an internal
 * return type does not compile).
 */

/** A core:database [TaskEntity] row — the mobile-agreed `tasks` schema (#95). */
internal fun taskEntity(
    id: String = "id-1",
    title: String = "Task",
    memo: String? = null,
    importance: Int? = 2,
    estimatedMinutes: Int? = null,
    sourceExcerpt: String? = null,
    status: String = "active",
    parentId: String? = null,
    sortOrder: Long = 1024L,
    editedAt: String? = null,
    createdAt: String = "2026-01-01T00:00:00.000Z",
    updatedAt: String = "2026-01-01T00:00:00.000Z",
    deletedAt: String? = null,
): TaskEntity = TaskEntity(
    id = id,
    title = title,
    memo = memo,
    importance = importance,
    estimatedMinutes = estimatedMinutes,
    sourceExcerpt = sourceExcerpt,
    status = status,
    parentId = parentId,
    sortOrder = sortOrder,
    editedAt = editedAt,
    createdAt = createdAt,
    updatedAt = updatedAt,
    deletedAt = deletedAt,
)

/** A domain [Todo] value (parent row). */
internal fun todo(
    id: String = "id-1",
    title: String = "Task",
    importance: Importance = Importance.MEDIUM,
    status: TaskStatus = TaskStatus.ACTIVE,
    estimatedMinutes: Int? = null,
    memo: String? = null,
    sourceExcerpt: String? = null,
    subtasks: List<Subtask> = emptyList(),
): Todo = Todo(
    id = id,
    title = title,
    importance = importance,
    status = status,
    estimatedMinutes = estimatedMinutes,
    memo = memo,
    sourceExcerpt = sourceExcerpt,
    subtasks = subtasks,
)

/** A domain [Subtask] child row. */
internal fun subtask(
    id: String = "sub-1",
    title: String = "Step",
    isDone: Boolean = false,
    parentId: String = "id-1",
): Subtask = Subtask(id = id, title = title, isDone = isDone, parentId = parentId)

/** A home-screen [TodoContract.State] snapshot. */
internal fun todoState(
    active: List<Todo> = emptyList(),
    done: List<Todo> = emptyList(),
    isLoading: Boolean = false,
    editTargetId: String? = null,
): TodoContract.State = TodoContract.State(
    active = active,
    done = done,
    isLoading = isLoading,
    editTargetId = editTargetId,
)
