package com.untangle.feature.todo

import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.database.model.TaskEntity
import com.untangle.feature.todo.domain.model.revisit.RevisitRecord
import com.untangle.feature.todo.domain.model.todo.Importance
import com.untangle.feature.todo.domain.model.todo.Subtask
import com.untangle.feature.todo.domain.model.todo.TaskStatus
import com.untangle.feature.todo.domain.model.todo.Todo
import com.untangle.feature.todo.domain.model.todo.TodoEditDraft
import com.untangle.feature.todo.presentation.TodoContract
import com.untangle.feature.todo.presentation.revisit.RevisitContract
import java.time.Instant
import java.time.LocalDate

/** [plannedFor] 기본값은 `null`(미배정) — 배정일을 보는 테스트는 반드시 명시해야 vacuous green이 아니다. */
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
    remindAt: String? = null,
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
    remindAt = remindAt,
)

internal fun todo(
    id: String = "id-1",
    title: String = "Task",
    importance: Importance = Importance.MEDIUM,
    status: TaskStatus = TaskStatus.ACTIVE,
    estimatedMinutes: Int? = null,
    memo: String? = null,
    sourceExcerpt: String? = null,
    remindAt: Instant? = null,
    subtasks: List<Subtask> = emptyList(),
): Todo = Todo(
    id = id,
    title = title,
    importance = importance,
    status = status,
    estimatedMinutes = estimatedMinutes,
    memo = memo,
    sourceExcerpt = sourceExcerpt,
    remindAt = remindAt,
    subtasks = subtasks,
)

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

internal fun todoState(
    active: List<Todo> = emptyList(),
    done: List<Todo> = emptyList(),
    isLoading: Boolean = false,
    editTargetId: String? = null,
    editOrigin: Todo? = null,
    editDraft: TodoEditDraft? = null,
    collapsedIds: Set<String> = emptySet(),
): TodoContract.State = TodoContract.State(
    active = active,
    done = done,
    isLoading = isLoading,
    editTargetId = editTargetId,
    editOrigin = editOrigin,
    editDraft = editDraft,
    collapsedIds = collapsedIds,
)

/**
 * mockk 대신 실체를 쓰는 이유: 검증 대상이 "불렀는가"가 아니라 **어떤 이름·키·값으로 나갔는가**다.
 * 파라미터 맵은 호출부가 넘긴 그대로 보관한다(GA4 정규화는 core:analytics 소관).
 */
internal class RecordingAnalyticsHelper : AnalyticsHelper {

    val events = mutableListOf<Pair<String, Map<String, Any?>>>()

    override fun logEvent(type: String, params: Map<String, Any?>) {
        events += type to params
    }

    override fun setUserId(id: String?) = Unit

    override fun setUserProperty(name: String, value: String?) = Unit

    fun ofType(type: String): List<Map<String, Any?>> =
        events.filter { it.first == type }.map { it.second }

    fun single(type: String): Map<String, Any?> = ofType(type).single()
}

internal fun revisitEntry(
    id: String = "e-1",
    title: String = "지난 할 일",
    isDone: Boolean = false,
): RevisitRecord.Entry = RevisitRecord.Entry(id = id, title = title, isDone = isDone)

internal fun revisitRecord(
    day: LocalDate = LocalDate.of(2026, 7, 21),
    entries: List<RevisitRecord.Entry> = emptyList(),
): RevisitRecord = RevisitRecord(day = day, entries = entries)

internal fun revisitState(
    phase: RevisitContract.State.Phase = RevisitContract.State.Phase.Show,
    userName: String? = null,
    record: RevisitRecord? = null,
): RevisitContract.State = RevisitContract.State(phase = phase, userName = userName, record = record)
