package com.untangle.feature.todo.data.repository

import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.model.SubtaskProgress as SubtaskProgressEntity
import com.untangle.core.database.model.TaskEntity
import com.untangle.feature.todo.domain.model.todo.Importance
import com.untangle.feature.todo.domain.model.todo.Subtask
import com.untangle.feature.todo.domain.model.todo.SubtaskProgress
import com.untangle.feature.todo.domain.model.todo.TaskStatus
import com.untangle.feature.todo.domain.model.todo.Todo
import com.untangle.feature.todo.domain.model.todo.TodoHome
import com.untangle.feature.todo.domain.repository.TodoRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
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
 * actually used). This file is the slice's whole schema-contract boundary — everything the #95
 * contract makes the consuming feature responsible for lives here and nowhere else:
 *  - the Entity↔domain **ACL** (explicit `when` mappings for status/importance — never
 *    `valueOf`/`.name`/`.ordinal`), so `TaskEntity` never leaks past `data/repository/`;
 *  - **UUID id generation** ([UUID.randomUUID] on insert — the DAO only stores what it is given);
 *  - **timestamp stamping** in the pinned UTC ISO-8601-ms format ([utcNowIsoMillis]):
 *    insert stamps `createdAt = updatedAt = now`, a user content edit stamps
 *    `editedAt = updatedAt = now`, a status flip refreshes `updatedAt` only;
 *  - **`sort_order` slot claiming** ([TaskDao.nextSortOrder] before every insert) and
 *  - **soft delete** ([TaskDao.softDelete] — there is no hard-DELETE path).
 *
 * [observeHome] `combine`s the DAO's three section streams (active/done/archived — all parents
 * only) with the subtask-progress aggregate **and the actual child rows** (`observeSubtasks()`,
 * §4-B follow-up), joining each parent to its roll-up and its run-ordered [Subtask] list by
 * `parentId`. Splitting into five Flows keeps the queries trivial (no @Relation graph) while the
 * join here builds the [Todo.subtaskProgress] + [Todo.nextStep] + [Todo.subtasks] the home card's
 * inline expand and the edit sheet need. (The DAO's parameterized `observeSubtasks(parentId)`
 * overload stays unconsumed for now — the edit sheet resolves its live target from this same home
 * stream via the screen state, so a second per-parent subscription would be redundant.)
 */
internal class LocalTodoRepository @Inject constructor(
    private val dao: TaskDao,
) : TodoRepository {

    override fun observeHome(): Flow<TodoHome> = combine(
        dao.observeActive(),
        dao.observeDone(),
        dao.observeSubtaskProgress(),
        dao.observeSubtasks(),
    ) { active, done, progress, children ->
        val progressByParent: Map<String, SubtaskProgressEntity> = progress.associateBy { it.parentId }
        // Child rows arrive (parent_id, sort_order)-ordered, so each group is already
        // run-ordered (§5: array order = run order).
        val childrenByParent: Map<String?, List<TaskEntity>> = children.groupBy { it.parentId }
        fun TaskEntity.joined(): Todo = toDomain(progressByParent[id], childrenByParent[id].orEmpty())
        TodoHome(
            active = active.map { it.joined() },
            done = done.map { it.joined() },
        )
    }

    // 보관함 page (#99): a lean list — archived cards render title-only (restore on tap), so no
    // subtask-progress / child-row join is needed. Maps each row through the same ACL as the home.
    override fun observeArchived(): Flow<List<Todo>> =
        dao.observeArchived().map { rows -> rows.map { it.toDomain(progress = null, children = emptyList()) } }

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

/**
 * ACL mapping: Room persistence shape (+ its subtask aggregate + child rows) → pure domain value.
 * `importance`/`status` come back through the explicit code mappings below. Child entities
 * collapse to the lean [Subtask] (id/title/isDone) — the expanded list needs nothing more.
 * Confined to `data/repository/` — nothing above this layer references [TaskEntity].
 */
private fun TaskEntity.toDomain(progress: SubtaskProgressEntity?, children: List<TaskEntity>): Todo = Todo(
    id = id,
    title = title,
    importance = importance.toImportance(),
    status = status.toTaskStatus(),
    estimatedMinutes = estimatedMinutes,
    memo = memo,
    sourceExcerpt = sourceExcerpt,
    subtaskProgress = progress?.let { SubtaskProgress(done = it.doneCount, total = it.totalCount) },
    nextStep = progress?.nextTitle,
    subtasks = children.map { child ->
        Subtask(
            id = child.id,
            title = child.title,
            isDone = child.status.toTaskStatus() == TaskStatus.DONE,
        )
    },
)

/** Domain→column: the canonical lowercase status string (#95) — explicit `when`, never `.name`. */
private fun TaskStatus.toCode(): String = when (this) {
    TaskStatus.ACTIVE -> "active"
    TaskStatus.DONE -> "done"
    TaskStatus.ARCHIVED -> "archived"
}

/**
 * Column→domain status. Reads reaching this app only ever carry the three canonical strings
 * (this repository is the only writer); SQLite CHECKs are not expressible in Room, so an
 * out-of-domain value degrades defensively to [TaskStatus.ACTIVE] instead of crashing the UI.
 */
private fun String.toTaskStatus(): TaskStatus = when (this) {
    "active" -> TaskStatus.ACTIVE
    "done" -> TaskStatus.DONE
    "archived" -> TaskStatus.ARCHIVED
    else -> TaskStatus.ACTIVE
}

/** Domain→column: the integer importance code 1|2|3 (#95) — explicit `when`, never `.ordinal`. */
private fun Importance.toCode(): Int = when (this) {
    Importance.HIGH -> 1
    Importance.MEDIUM -> 2
    Importance.LOW -> 3
}

/**
 * Column→domain importance. A stored `NULL` (미지정) falls back to [Importance.LOW] — 미지정 기본
 * Low로 통일 (#99/#100, 구 MEDIUM 폴백에서 변경; 일치: 수동 추가 기본도 Low). No current write path
 * stores NULL (the domain enum is non-null), so this only affects future AI/서버 rows; revisit a
 * nullable domain promotion when those paths start producing 미지정. Out-of-domain codes degrade to
 * LOW defensively as well (CHECKs are not enforced by Room).
 */
private fun Int?.toImportance(): Importance = when (this) {
    1 -> Importance.HIGH
    2 -> Importance.MEDIUM
    // 3 | null(미지정) | 범위 밖 — 미지정/불명은 Low로 통일 (기본 Low, #99/#100).
    else -> Importance.LOW
}

/**
 * Now, in the mobile-pinned timestamp format: **UTC ISO-8601 with fixed 3-digit milliseconds**
 * (`YYYY-MM-DDTHH:mm:ss.SSS'Z'`, always 24 chars — lexicographic order == chronological order;
 * same pin as the `TaskEntity` KDoc). `.SSS` always renders exactly three digits (`ISO_INSTANT`
 * would drop trailing zeros) and [Locale.ROOT] keeps the digits ASCII on every device locale.
 * Feature-owned on purpose (강한 디커플링 — the ImportanceBridge-duplication precedent, #92):
 * feature:chat keeps its own copy.
 */
private fun utcNowIsoMillis(): String = TIMESTAMP_FORMAT.format(Instant.now())

private val TIMESTAMP_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.ROOT).withZone(ZoneOffset.UTC)
