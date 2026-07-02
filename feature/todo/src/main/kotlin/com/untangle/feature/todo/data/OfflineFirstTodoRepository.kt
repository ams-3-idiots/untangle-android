package com.untangle.feature.todo.data

import android.util.Log
import com.untangle.core.database.dao.TodoDao
import com.untangle.core.database.model.TodoEntity
import com.untangle.core.network.checkResponse
import com.untangle.core.network.error.HttpResponseException
import com.untangle.core.network.error.isCommonErrorHandling
import com.untangle.core.network.error.matchErrorTypeOrNull
import com.untangle.feature.todo.data.remote.TodoDto
import com.untangle.feature.todo.data.remote.TodoSyncService
import com.untangle.feature.todo.data.remote.toEntity
import com.untangle.feature.todo.domain.Priority
import com.untangle.feature.todo.domain.SyncError
import com.untangle.feature.todo.domain.Todo
import com.untangle.feature.todo.domain.TodoErrorType
import com.untangle.feature.todo.domain.TodoRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject

/**
 * Offline-first [TodoRepository] backed by the Room [TodoDao] (single source of truth).
 *
 * The [TodoDao] is injected from the Hilt graph provided by core:database; this feature
 * declares `implementation(projects.core.database)` in its own build script per the
 * module-dependency-contract (features may depend on core:database directly, and only
 * when actually used). The Entity<->domain mapping (ACL) lives here so `TodoEntity`
 * never leaks past `data/`.
 *
 * [TEA-256] 예시/데모 — 제품 동작·서버 계약 미확정: [refreshTodos] adds the remote leg of the
 * pipeline (feature-owned [TodoSyncService] → `checkResponse` unwrap → `runCatching`
 * translation → Room merge). In debug builds the request is served by the registered
 * `MockFixture` (`GET /todos`); observe the run under logcat tags `UntangleMock`
 * (transport HIT/MISS) and `UntangleSync` (translation branches, this file).
 */
internal class OfflineFirstTodoRepository @Inject constructor(
    private val dao: TodoDao,
    private val service: TodoSyncService,
) : TodoRepository {

    override fun observeTodos(): Flow<List<Todo>> =
        dao.observeAll().map { entities -> entities.map(TodoEntity::toDomain) }

    override suspend fun toggleDone(id: Long, done: Boolean) = dao.setDone(id, done)

    override suspend fun delete(id: Long) = dao.deleteById(id)

    /**
     * Remote → Room sync. The `runCatching { checkResponse(...) }` below is this feature's
     * **only** exception-translation point (api-dto-code-gen §7): `HttpResponseException`
     * (non-2xx), `IOException` (offline/transport — no CallAdapter, so it propagates as-is
     * from the suspend call) and anything else (deserialization, null body) are folded into
     * a [SyncError] value here and nowhere else.
     *
     * Success merges DTO→Entity rows into Room via upsert — **merge, not replace**: seeded/
     * locally created rows are never deleted, and server rows land in a reserved id range
     * (see `TodoDto.toEntity`), so refresh is idempotent. The screen hears about success
     * only through the observed Flow re-emitting (offline-first).
     */
    override suspend fun refreshTodos(): SyncError? =
        runCatching {
            // Unwrap + map in one step: 2xx+body → entities, non-2xx → HttpResponseException.
            checkResponse(service.getTodos()) { body ->
                body.todos.orEmpty().mapNotNull(TodoDto::toEntity)
            }
        }.fold(
            onSuccess = { entities ->
                entities.forEach { dao.upsert(it) }
                Log.d(SYNC_TAG, "refreshTodos: success — merged ${entities.size} server todos into Room (SSOT); screen updates via the observed Flow")
                null
            },
            onFailure = Throwable::toSyncError,
        )
}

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
