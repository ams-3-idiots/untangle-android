package com.untangle.feature.todo.data.mapper

import com.untangle.core.common.model.Importance
import com.untangle.core.common.model.TaskStatus
import com.untangle.core.database.model.TaskEntity
import com.untangle.feature.todo.domain.model.revisit.RevisitRecord
import com.untangle.feature.todo.domain.model.todo.Subtask
import com.untangle.feature.todo.domain.model.todo.Todo

/**
 * [TaskEntity] ↔ 도메인의 ACL 경계 — Entity는 이 파일 밖(`data/` 너머)으로 새지 않는다. code↔enum은
 * explicit `when`(`valueOf`/`.name`/`.ordinal` 금지), 도메인 밖/NULL 값은 방어적 degrade(UI를 죽이지
 * 않는다). 동작은 TaskMapperTest가 고정한다.
 */

/** 부모 행 → [Todo] (`subtasks = emptyList()` — 자식 조인은 UseCase 소관). */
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
 * 자식 행 → [Subtask]. `parent_id IS NOT NULL` 쿼리에서 오므로 예외적 null parentId는 `""`로
 * degrade(groupBy가 못 붙일 뿐 크래시 없음). `estimatedMinutes`는 폴백 없는 순수 통과(NULL = 미지정)
 * — 여기서 떨어뜨리면 AI가 쓴 값이 DB엔 닿고 화면엔 오지 않는다.
 */
internal fun TaskEntity.toSubtask(): Subtask = Subtask(
    id = id,
    title = title,
    isDone = status.toTaskStatus() == TaskStatus.DONE,
    parentId = parentId.orEmpty(),
    estimatedMinutes = estimatedMinutes,
)

/** 지난 날짜 배정 행 → Revisit 한 줄 — 회고 화면이라 제목·완료 여부만 싣는다(보관·삭제 행은 DAO가 걸러낸다). */
internal fun TaskEntity.toRevisitEntry(): RevisitRecord.Entry = RevisitRecord.Entry(
    id = id,
    title = title,
    isDone = status.toTaskStatus() == TaskStatus.DONE,
)

/** Domain→column 소문자 status — explicit `when`, `.name` 금지. */
internal fun TaskStatus.toCode(): String = when (this) {
    TaskStatus.ACTIVE -> "active"
    TaskStatus.DONE -> "done"
    TaskStatus.ARCHIVED -> "archived"
}

/** Column→domain status — CHECK을 Room이 강제하지 못하므로 도메인 밖 값은 ACTIVE로 방어적 degrade. */
internal fun String.toTaskStatus(): TaskStatus = when (this) {
    "active" -> TaskStatus.ACTIVE
    "done" -> TaskStatus.DONE
    "archived" -> TaskStatus.ARCHIVED
    else -> TaskStatus.ACTIVE
}

/** Domain→column 정수 importance 1|2|3 — explicit `when`, `.ordinal` 금지. */
internal fun Importance.toCode(): Int = when (this) {
    Importance.HIGH -> 1
    Importance.MEDIUM -> 2
    Importance.LOW -> 3
}

/**
 * Column→domain importance — NULL(미지정)·범위 밖은 [Importance.LOW] 폴백(수동 추가 기본과 일치).
 * 현재 NULL 쓰기 경로 없음 — AI/서버가 미지정을 만들기 시작하면 nullable 승격 검토.
 */
internal fun Int?.toImportance(): Importance = when (this) {
    1 -> Importance.HIGH
    2 -> Importance.MEDIUM
    // 3 | null(미지정) | 범위 밖 — 전부 Low로 통일.
    else -> Importance.LOW
}
