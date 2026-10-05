package com.untangle.feature.todo.data.mapper

import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.database.model.TaskEntity
import com.untangle.feature.todo.domain.model.Subtask
import com.untangle.feature.todo.domain.model.TaskStatus
import com.untangle.feature.todo.domain.model.Todo
import java.time.Instant
import java.time.LocalDate

/**
 * code↔enum은 explicit `when`으로만 — `valueOf`/`.name`/`.ordinal`은 컬럼 값을 enum 선언 순서에
 * 묶어 버린다. 도메인 밖·NULL 값은 UI를 죽이지 않도록 방어적으로 degrade한다.
 */

internal fun TaskEntity.toDomain(): Todo = Todo(
    id = id,
    title = title,
    status = status.toTaskStatus(),
    estimatedMinutes = estimatedMinutes,
    memo = memo,
    remindAt = remindAt.toInstantOrNull(),
    subtasks = emptyList(),
    focusedSeconds = focusedSeconds,
    completedAt = completedAt.toInstantOrNull(),
    isSample = isSample,
    plannedFor = plannedFor.toLocalDateOrNull(),
)

/**
 * null parentId는 `""`로 degrade — groupBy가 못 붙일 뿐 크래시는 없다.
 * `estimatedMinutes`는 폴백 없는 순수 통과 — 떨어뜨리면 AI가 쓴 값이 DB엔 닿고 화면엔 오지 않는다.
 */
internal fun TaskEntity.toSubtask(): Subtask = Subtask(
    id = id,
    title = title,
    isDone = status.toTaskStatus() == TaskStatus.DONE,
    parentId = parentId.orEmpty(),
    estimatedMinutes = estimatedMinutes,
    focusedSeconds = focusedSeconds,
    completedAt = completedAt.toInstantOrNull(),
)

private fun String?.toInstantOrNull(): Instant? =
    this?.let { stamp -> runCatchingCancellable { Instant.parse(stamp) }.getOrNull() }

private fun String?.toLocalDateOrNull(): LocalDate? =
    this?.let { day -> runCatchingCancellable { LocalDate.parse(day) }.getOrNull() }

internal fun TaskStatus.toCode(): String = when (this) {
    TaskStatus.ACTIVE -> "active"
    TaskStatus.DONE -> "done"
    TaskStatus.ARCHIVED -> "archived"
}

/** Room이 CHECK 제약을 표현하지 못해 도메인 밖 값이 들어올 수 있다 → ACTIVE degrade. */
internal fun String.toTaskStatus(): TaskStatus = when (this) {
    "active" -> TaskStatus.ACTIVE
    "done" -> TaskStatus.DONE
    "archived" -> TaskStatus.ARCHIVED
    else -> TaskStatus.ACTIVE
}
