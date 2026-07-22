package com.untangle.feature.todo

import com.untangle.core.common.model.Importance
import com.untangle.core.common.model.TaskStatus
import com.untangle.core.database.model.TaskEntity
import com.untangle.feature.todo.domain.model.revisit.RevisitRecord
import com.untangle.feature.todo.domain.model.todo.Subtask
import com.untangle.feature.todo.domain.model.todo.Todo
import com.untangle.feature.todo.presentation.TodoContract
import com.untangle.feature.todo.presentation.revisit.RevisitContract
import java.time.LocalDate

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

/**
 * A core:database [TaskEntity] row — the mobile-agreed `tasks` schema (#95).
 *
 * [plannedFor] is the day-assignment axis (#141, `'YYYY-MM-DD'` logical day); it defaults to `null`
 * (미배정) because the read-side mappers ignore it — tests that care set it explicitly.
 */
internal fun taskEntity(
    id: String = "id-1",
    title: String = "Task",
    memo: String? = null,
    importance: Int? = 2,
    estimatedMinutes: Int? = null,
    plannedFor: String? = null,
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
    plannedFor = plannedFor,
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

/**
 * A domain [Subtask] child row. [estimatedMinutes] defaults to `null` (미지정 — 사용자가 직접 추가한
 * 하위작업의 현행 동작); AI 쪼개기가 채운 값을 다루는 테스트만 명시한다 (#157).
 */
internal fun subtask(
    id: String = "sub-1",
    title: String = "Step",
    isDone: Boolean = false,
    parentId: String = "id-1",
    estimatedMinutes: Int? = null,
): Subtask = Subtask(
    id = id,
    title = title,
    isDone = isDone,
    parentId = parentId,
    estimatedMinutes = estimatedMinutes,
)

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

// ---- Revisit (#141) -----------------------------------------------------------------------------

/** One line of a past day's record — 제목·완료 여부만 든다(회고 화면이라). */
internal fun revisitEntry(
    id: String = "e-1",
    title: String = "지난 할 일",
    isDone: Boolean = false,
): RevisitRecord.Entry = RevisitRecord.Entry(id = id, title = title, isDone = isDone)

/**
 * A past-day snapshot. [day]는 임의의 과거 날짜 — 화면 문구·정렬은 날짜와 무관하므로 대부분의
 * 테스트가 그대로 둔다(entries만 바꾼다).
 */
internal fun revisitRecord(
    day: LocalDate = LocalDate.of(2026, 7, 21),
    entries: List<RevisitRecord.Entry> = emptyList(),
): RevisitRecord = RevisitRecord(day = day, entries = entries)

/** A [RevisitContract.State] snapshot — 화면 문구는 전부 이 값의 순수 파생이다. */
internal fun revisitState(
    phase: RevisitContract.State.Phase = RevisitContract.State.Phase.Show,
    userName: String? = null,
    record: RevisitRecord? = null,
): RevisitContract.State = RevisitContract.State(phase = phase, userName = userName, record = record)
