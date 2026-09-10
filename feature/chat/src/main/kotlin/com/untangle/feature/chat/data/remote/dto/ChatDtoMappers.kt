package com.untangle.feature.chat.data.remote.dto

import com.untangle.core.database.model.TaskEntity
import com.untangle.feature.chat.domain.model.ChangeType
import com.untangle.feature.chat.domain.model.ChatTurn
import com.untangle.feature.chat.domain.model.Importance
import com.untangle.feature.chat.domain.model.SessionSubtask
import com.untangle.feature.chat.domain.model.SessionTask
import com.untangle.feature.chat.domain.model.Task
import com.untangle.feature.chat.domain.model.TurnOutcome
import com.untangle.feature.chat.domain.model.DecomposeResult
import com.untangle.feature.chat.domain.model.DumpResult
import com.untangle.feature.chat.domain.model.SingleAddResult
import com.untangle.feature.chat.domain.model.SuggestResult

/** DIVERGENCE: missing/unknown → LOW. `TaskMapper.fromCode`의 null→MEDIUM과 다른 폴백이다. */
internal fun Int?.toImportanceOrLow(): Importance = when (this) {
    1 -> Importance.HIGH
    2 -> Importance.MEDIUM
    3 -> Importance.LOW
    else -> Importance.LOW
}

/** `ifBlank { null }` — 서버가 보낸 빈 문자열은 "값 없음"이지 빈 마감일이 아니다. */
internal fun TaskDraftDto.toTask(): Task = Task(
    title = title.orEmpty(),
    memo = memo?.ifBlank { null },
    importance = importance.toImportanceOrLow(),
    estimatedMinutes = estimatedMinutes,
    dueDate = dueDate?.ifBlank { null },
    dueTime = dueTime?.ifBlank { null },
    reminderMinutesBefore = reminderMinutesBefore,
    sourceExcerpt = sourceExcerpt?.ifBlank { null },
)

internal fun DumpResponse.toDumpResult(sessionId: String?): DumpResult = DumpResult(
    sessionId = sessionId,
    tasks = tasks.orEmpty().map { it.toTask() },
    assistantText = assistantText.orEmpty(),
)

internal fun SingleAddResponse.toSingleAddResult(sessionId: String?): SingleAddResult = SingleAddResult(
    sessionId = sessionId,
    task = task?.toTask(),
    assistantText = assistantText.orEmpty(),
)

internal fun DecomposeResponse.toDecomposeResult(): DecomposeResult = DecomposeResult(
    sessionId = sessionId.orEmpty(),
    items = items?.map { it.toTask() },
    options = options.orEmpty(),
    firstStep = firstStep?.toTask(),
    assistantText = assistantText.orEmpty(),
)

internal fun SuggestResponse.toSuggestResult(sessionId: String?): SuggestResult = SuggestResult(
    sessionId = sessionId,
    nowTaskTitle = nowTask?.title,
    nowTaskReason = nowTask?.reason.orEmpty(),
    nowTaskFirstStep = nowTask?.firstStep,
    assistantText = assistantText.orEmpty(),
)

/** `importance`는 정수 코드 그대로 — 서버는 도메인 enum이 아니라 wire 코드를 기대한다. */
internal fun TaskEntity.toTodayTaskDto(done: Boolean): TodayTaskDto = TodayTaskDto(
    clientTaskId = id,
    title = title,
    done = done,
    importance = importance,
    estimatedMinutes = estimatedMinutes,
    memo = memo,
)

/**
 * 턴 종류는 [ChatTurnResponse.type]만 본다 — 다른 필드 유무로 추론하면 서버가 새 종류를 추가할 때
 * 엉뚱한 화면이 그려진다. `tasks`가 `null`인 `tasks` 턴은 [ChatTurn.Unknown]이다: 목록을 바꾸겠다면서
 * 목록이 없는 응답으로 기기의 할 일을 지울 수는 없다(빈 배열은 "전부 삭제"라 그대로 통과한다).
 */
internal fun ChatTurnResponse.toChatTurn(): ChatTurn {
    // 빈 말풍선 방지 — 그릴 문장이 없으면 종류를 따지지 않는다.
    val text = message?.takeIf { it.isNotBlank() } ?: return ChatTurn.Unknown(message.orEmpty())
    return when (type) {
        "chat" -> ChatTurn.Chat(text, options.orEmpty())
        "tasks" -> {
            val dtos = tasks ?: return ChatTurn.Unknown(text)
            val mapped = dtos.mapNotNull { it.toSessionTask() }
            if (dtos.isNotEmpty() && mapped.isEmpty()) return ChatTurn.Unknown(text)
            ChatTurn.Tasks(outcome.toTurnOutcome(), text, options.orEmpty(), mapped, dtos.toChanges())
        }
        else -> ChatTurn.Unknown(text)
    }
}

internal fun SessionTask.toRequestDto(): SessionTaskRequestDto = SessionTaskRequestDto(
    id = id,
    title = title,
    description = description,
    remindAt = remindAt,
    estimatedMinutes = estimatedMinutes,
    subtasks = subtasks.map { SubtaskRequestDto(id = it.id, title = it.title) },
)

/** id·제목 없는 항목은 그 항목만 버린다 — 한 줄 때문에 스냅샷 전체를 잃지 않는다. */
private fun SessionTaskDto.toSessionTask(): SessionTask? {
    val taskId = id?.takeIf { it.isNotBlank() } ?: return null
    val taskTitle = title?.takeIf { it.isNotBlank() } ?: return null
    return SessionTask(
        id = taskId,
        title = taskTitle,
        description = description.orEmpty(),
        remindAt = remindAt,
        estimatedMinutes = estimatedMinutes,
        subtasks = subtasks.orEmpty().mapNotNull { it.toSessionSubtask() },
    )
}

private fun SubtaskDto.toSessionSubtask(): SessionSubtask? {
    val subtaskId = id?.takeIf { it.isNotBlank() } ?: return null
    val subtaskTitle = title?.takeIf { it.isNotBlank() } ?: return null
    return SessionSubtask(id = subtaskId, title = subtaskTitle)
}

/** 모르는 값은 실패가 아니다 — 결과 목록은 그대로 쓰고 분류만 포기한다. */
private fun String?.toTurnOutcome(): TurnOutcome = when (this) {
    "dumped" -> TurnOutcome.DUMPED
    "splited", "split" -> TurnOutcome.SPLIT
    else -> TurnOutcome.UNKNOWN
}

/** 항목과 하위 단계가 한 맵을 쓴다 — 화면은 id로만 찾는다. */
private fun List<SessionTaskDto>.toChanges(): Map<String, ChangeType> = buildMap {
    for (task in this@toChanges) {
        putChange(task.id, task.changeType)
        task.subtasks.orEmpty().forEach { putChange(it.id, it.changeType) }
    }
}

/** `created`/`edited`가 아닌 값은 unchanged라 담지 않는다. */
private fun MutableMap<String, ChangeType>.putChange(id: String?, changeType: String?) {
    val key = id?.takeIf { it.isNotBlank() } ?: return
    put(key, changeType.toChangeTypeOrNull() ?: return)
}

private fun String?.toChangeTypeOrNull(): ChangeType? = when (this?.lowercase()) {
    "created" -> ChangeType.CREATED
    "edited" -> ChangeType.EDITED
    else -> null
}
