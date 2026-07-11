package com.untangle.feature.todo.data.mapper

import com.untangle.core.common.model.Importance
import com.untangle.core.common.model.TaskStatus
import com.untangle.core.database.model.TaskEntity
import com.untangle.feature.todo.domain.model.todo.Subtask
import com.untangle.feature.todo.domain.model.todo.Todo

/**
 * The todo slice's whole schema-contract boundary (ACL) between core:database's [TaskEntity]
 * (the mobile-agreed `tasks` schema, #95) and the pure domain values. Extracted out of the
 * repository in #108 so [com.untangle.feature.todo.data.repository.TodoRepositoryImpl] can stay a
 * thin stream-mapper. Everything the #95 contract makes the consuming feature responsible for on
 * the *read* side lives here and nowhere else:
 *  - the code↔enum mappings for `status`/`importance` — explicit `when` (never
 *    `valueOf`/`.name`/`.ordinal`), so `TaskEntity` never leaks past `data/`;
 *  - out-of-domain / NULL values degrade defensively (never crash the UI): unknown status → ACTIVE,
 *    NULL/unknown importance → LOW (todo's 미지정 기본 Low, #99/#100).
 *
 * [Importance]/[TaskStatus] are the shared core:common types (#110). `internal` — confined to the
 * feature's `data/` layer.
 */

/**
 * Parent row → domain [Todo] with `subtasks = emptyList()`. The children are attached upstream by
 * [com.untangle.feature.todo.domain.usecase.ObserveHomeTodosUseCase] (repository stays thin, #108).
 */
internal fun TaskEntity.toDomain(): Todo = Todo(
    id = id,
    title = title,
    importance = importance.toImportance(),
    status = status.toTaskStatus(),
    estimatedMinutes = estimatedMinutes,
    memo = memo,
    sourceExcerpt = sourceExcerpt,
    subtasks = emptyList(),
)

/**
 * Child row → the lean [Subtask] (id / title / isDone / parentId). Rows reaching this mapper come
 * from `TaskDao.observeSubtasks()` (`parent_id IS NOT NULL`), so [parentId] is non-null in
 * practice; an unexpected null degrades to `""` (the use case's `groupBy` then simply never
 * attaches it, rather than crashing).
 */
internal fun TaskEntity.toSubtask(): Subtask = Subtask(
    id = id,
    title = title,
    isDone = status.toTaskStatus() == TaskStatus.DONE,
    parentId = parentId.orEmpty(),
)

/** Domain→column: the canonical lowercase status string (#95) — explicit `when`, never `.name`. */
internal fun TaskStatus.toCode(): String = when (this) {
    TaskStatus.ACTIVE -> "active"
    TaskStatus.DONE -> "done"
    TaskStatus.ARCHIVED -> "archived"
}

/**
 * Column→domain status. Reads reaching this app only ever carry the three canonical strings
 * (this feature's repository is the only writer); SQLite CHECKs are not expressible in Room, so an
 * out-of-domain value degrades defensively to [TaskStatus.ACTIVE] instead of crashing the UI.
 */
internal fun String.toTaskStatus(): TaskStatus = when (this) {
    "active" -> TaskStatus.ACTIVE
    "done" -> TaskStatus.DONE
    "archived" -> TaskStatus.ARCHIVED
    else -> TaskStatus.ACTIVE
}

/** Domain→column: the integer importance code 1|2|3 (#95) — explicit `when`, never `.ordinal`. */
internal fun Importance.toCode(): Int = when (this) {
    Importance.HIGH -> 1
    Importance.MEDIUM -> 2
    Importance.LOW -> 3
}

/**
 * Column→domain importance. A stored `NULL` (미지정) falls back to [Importance.LOW] — 미지정 기본
 * Low로 통일 (#99/#100; 일치: 수동 추가 기본도 Low). No current write path stores NULL (the domain
 * enum is non-null), so this only affects future AI/서버 rows; revisit a nullable domain promotion
 * when those paths start producing 미지정. Out-of-domain codes degrade to LOW defensively as well
 * (CHECKs are not enforced by Room).
 */
internal fun Int?.toImportance(): Importance = when (this) {
    1 -> Importance.HIGH
    2 -> Importance.MEDIUM
    // 3 | null(미지정) | 범위 밖 — 미지정/불명은 Low로 통일 (기본 Low, #99/#100).
    else -> Importance.LOW
}
