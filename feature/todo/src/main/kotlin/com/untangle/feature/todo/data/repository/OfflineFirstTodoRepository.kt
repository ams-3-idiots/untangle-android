package com.untangle.feature.todo.data.repository

import android.util.Log
import com.untangle.core.database.dao.TodoDao
import com.untangle.core.database.model.SubtaskProgress as SubtaskProgressEntity
import com.untangle.core.database.model.TodoEntity
import com.untangle.core.network.error.HttpResponseException
import com.untangle.core.network.error.isCommonErrorHandling
import com.untangle.core.network.error.matchErrorTypeOrNull
import com.untangle.feature.todo.data.remote.datasource.TodoRemoteDataSource
import com.untangle.feature.todo.data.remote.dto.TodoDto
import com.untangle.feature.todo.data.remote.dto.toEntity
import com.untangle.feature.todo.domain.model.Importance
import com.untangle.feature.todo.domain.model.Subtask
import com.untangle.feature.todo.domain.model.SubtaskProgress
import com.untangle.feature.todo.domain.model.SyncError
import com.untangle.feature.todo.domain.model.TaskStatus
import com.untangle.feature.todo.domain.model.Todo
import com.untangle.feature.todo.domain.model.TodoErrorType
import com.untangle.feature.todo.domain.model.TodoHome
import com.untangle.feature.todo.domain.repository.TodoRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.io.IOException
import javax.inject.Inject

/**
 * Offline-first [TodoRepository] backed by the Room [TodoDao] (single source of truth), TEA-295.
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
 *
 * [TEA-256] 예시/데모 — 제품 동작·서버 계약 미확정: [refreshTodos] orchestrates the remote leg of
 * the pipeline. The network call + `checkResponse` unwrap live in [TodoRemoteDataSource]; this
 * repository folds the result (DTO→Entity merge on success, exception→[SyncError] translation on
 * failure). In debug builds the request is served by the registered `MockFixture` (`GET /todos`);
 * observe the run under logcat tags `UntangleMock` (transport HIT/MISS) and `UntangleSync`
 * (translation branches, this file).
 */
internal class OfflineFirstTodoRepository @Inject constructor(
    private val dao: TodoDao,
    private val remoteDataSource: TodoRemoteDataSource,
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

    override suspend fun add(title: String, importance: Importance, estimatedMinutes: Int?, parentId: Long?): Long =
        dao.upsert(
            TodoEntity(
                title = title,
                importance = importance.name,
                status = TaskStatus.ACTIVE.name,
                estimatedMinutes = estimatedMinutes,
                parentId = parentId,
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

    /**
     * Remote → Room sync. The unwrap (`checkResponse`) lives in [TodoRemoteDataSource]; the
     * `runCatching { remoteDataSource.fetchTodos() }` below is still this feature's **only**
     * exception-translation point (api-dto-code-gen §7): `HttpResponseException` (non-2xx),
     * `IOException` (offline/transport) and anything else (deserialization, null body) are folded
     * into a [SyncError] value here and nowhere else.
     *
     * Success merges DTO→Entity rows into Room via upsert — **merge, not replace**: seeded/locally
     * created rows are never deleted, and server rows land in a reserved id range (see
     * `TodoDto.toEntity`), so refresh is idempotent. The screen hears about success only through
     * the observed Flow re-emitting (offline-first).
     */
    override suspend fun refreshTodos(): SyncError? =
        runCatching { remoteDataSource.fetchTodos() }
            .fold(
                onSuccess = { dtos ->
                    val entities = dtos.mapNotNull(TodoDto::toEntity)
                    entities.forEach { dao.upsert(it) }
                    Log.d(SYNC_TAG, "refreshTodos: success — merged ${entities.size} server todos into Room (SSOT); screen updates via the observed Flow")
                    null
                },
                onFailure = Throwable::toSyncError,
            )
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

/**
 * Transport exception → feature domain error, the single when-branch of the slice.
 * Each branch logs one `UntangleSync` line — the logcat trail *is* the teaching aid
 * for the TEA-250 pipeline rehearsal [TEA-256].
 */
private fun Throwable.toSyncError(): SyncError = when (this) {
    is HttpResponseException -> translateHttp()

    // No CallAdapter in the stack: offline/timeout/socket failures arrive as plain IOException.
    is IOException -> SyncError.OFFLINE.also {
        Log.d(SYNC_TAG, "refreshTodos: transport failure (${javaClass.simpleName}) -> $it — Room cache keeps the screen alive")
    }

    else -> SyncError.UNKNOWN.also {
        Log.d(SYNC_TAG, "refreshTodos: unexpected failure (${javaClass.simpleName}: $message) -> $it")
    }
}

private fun HttpResponseException.translateHttp(): SyncError {
    // Feature-specific server error keys first (error body == TodoErrorType.type).
    val matched = matchErrorTypeOrNull<TodoErrorType>()
    return when {
        matched != null -> SyncError.UNKNOWN.also {
            Log.d(SYNC_TAG, "refreshTodos: HTTP $rawCode matched feature error key '${matched.type}' -> $it (placeholder — real reactions arrive with the backend)")
        }

        // 401/404/5xx — common-policy candidates (isCommonErrorHandling), split by rawCode.
        isCommonErrorHandling() -> when {
            rawCode == 401 -> SyncError.UNAUTHORIZED.also {
                Log.d(SYNC_TAG, "refreshTodos: HTTP 401 -> $it — session flow undecided (TokenProvider is a no-op seam)")
            }

            rawCode >= 500 -> SyncError.SERVER.also {
                Log.d(SYNC_TAG, "refreshTodos: HTTP $rawCode ($status) -> $it — temporary server failure, cache stays on screen")
            }

            else -> SyncError.UNKNOWN.also { // 404
                Log.d(SYNC_TAG, "refreshTodos: HTTP $rawCode ($status) -> $it, url=$errorRequestUrl")
            }
        }

        else -> SyncError.UNKNOWN.also {
            Log.d(SYNC_TAG, "refreshTodos: HTTP $rawCode ($status) -> $it, body=${cause?.message}, url=$errorRequestUrl")
        }
    }
}

/** Logcat tag of the sync pipeline demo — pair with `UntangleMock` (transport side) [TEA-256]. */
private const val SYNC_TAG = "UntangleSync"
