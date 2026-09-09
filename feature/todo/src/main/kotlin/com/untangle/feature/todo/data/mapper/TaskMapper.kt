package com.untangle.feature.todo.data.mapper

import com.untangle.core.common.result.runCatchingCancellable
import com.untangle.core.database.model.TaskEntity
import com.untangle.feature.todo.domain.model.revisit.RevisitRecord
import com.untangle.feature.todo.domain.model.todo.Importance
import com.untangle.feature.todo.domain.model.todo.Subtask
import com.untangle.feature.todo.domain.model.todo.TaskStatus
import com.untangle.feature.todo.domain.model.todo.Todo
import java.time.Instant

/**
 * code↔enum은 explicit `when`으로만 — `valueOf`/`.name`/`.ordinal`은 컬럼 값을 enum 선언 순서에
 * 묶어 버린다. 도메인 밖·NULL 값은 UI를 죽이지 않도록 방어적으로 degrade한다.
 */

internal fun TaskEntity.toDomain(): Todo = Todo(
    id = id,
    title = title,
    importance = importance.toImportance(),
    status = status.toTaskStatus(),
    estimatedMinutes = estimatedMinutes,
    memo = memo,
    sourceExcerpt = sourceExcerpt,
    remindAt = remindAt?.let { stamp -> runCatchingCancellable { Instant.parse(stamp) }.getOrNull() },
    subtasks = emptyList(),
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
)

internal fun TaskEntity.toRevisitEntry(): RevisitRecord.Entry = RevisitRecord.Entry(
    id = id,
    title = title,
    isDone = status.toTaskStatus() == TaskStatus.DONE,
)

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

internal fun Importance.toCode(): Int = when (this) {
    Importance.HIGH -> 1
    Importance.MEDIUM -> 2
    Importance.LOW -> 3
}

/**
 * NULL(미지정)·범위 밖은 [Importance.LOW] 폴백 — 수동 추가 기본과 일치. 지금은 NULL 쓰기 경로가
 * 없으므로, AI/서버가 미지정을 만들기 시작하면 nullable 승격을 검토해야 한다.
 */
internal fun Int?.toImportance(): Importance = when (this) {
    1 -> Importance.HIGH
    2 -> Importance.MEDIUM
    else -> Importance.LOW
}
