package com.untangle.feature.chat.data.remote.dto

import com.untangle.feature.chat.domain.model.ChangeType
import com.untangle.feature.chat.domain.model.ChatTurn
import com.untangle.feature.chat.domain.model.ChatResponseType
import com.untangle.feature.chat.domain.model.Question
import com.untangle.feature.chat.domain.model.QuestionAnswer
import com.untangle.feature.chat.domain.model.QuestionOption
import com.untangle.feature.chat.domain.model.Subtask
import com.untangle.feature.chat.domain.model.Task
import com.untangle.feature.chat.domain.model.TurnOutcome
import com.untangle.feature.chat.domain.model.toPlannedDateOrNull
import com.untangle.feature.chat.domain.model.toPlannedTimeOrNull
import java.util.UUID

/**
 * 턴 종류는 [ChatTurnResponse.type]만 본다 — 다른 필드 유무로 추론하면 서버가 새 종류를 추가할 때
 * 엉뚱한 화면이 그려진다. `tasks`가 `null`인 `tasks` 턴은 [ChatTurn.Unknown]이다: 목록을 바꾸겠다면서
 * 목록이 없는 응답은 그릴 것이 없다(빈 배열은 "반영할 항목 없음"이라 그대로 통과한다).
 */
internal fun ChatTurnResponse.toChatTurn(): ChatTurn {
    val responseType = when (type) {
        "chat" -> ChatResponseType.CHAT
        "question" -> ChatResponseType.QUESTION
        "tasks" -> ChatResponseType.TASKS
        else -> ChatResponseType.UNKNOWN
    }
    // 빈 말풍선 방지 — 그릴 문장이 없으면 종류를 따지지 않는다.
    val text = message?.takeIf { it.isNotBlank() } ?: return ChatTurn.Unknown(message.orEmpty(), responseType)
    return when (type) {
        "chat" -> {
            // 묶음이 있으면 최상위 options는 버린다 — 같은 턴에 선택지 패널과 질문 묶음을 함께 그리지 않는다.
            val bundle = questionBundle()
            if (bundle == null) ChatTurn.Chat(text, options.orEmpty())
            else ChatTurn.Chat(text, emptyList(), bundle.second, bundle.first)
        }
        "tasks" -> {
            val dtos = tasks ?: return ChatTurn.Unknown(text, responseType)
            val changes = mutableMapOf<String, ChangeType>()
            val mapped = dtos.mapNotNull { it.toTask(changes) }
            if (dtos.isNotEmpty() && mapped.isEmpty()) return ChatTurn.Unknown(text, responseType)
            ChatTurn.Tasks(outcome.toTurnOutcome(), text, options.orEmpty(), mapped, changes)
        }
        else -> ChatTurn.Unknown(text, responseType)
    }
}

internal fun Task.toRequestDto(): TaskRequestDto = TaskRequestDto(
    id = id,
    title = title,
    description = description,
    remindAt = remindAt,
    estimatedMinutes = estimatedMinutes,
    plannedFor = plannedFor,
    plannedTime = plannedTime,
    subtasks = subtasks.map { SubtaskRequestDto(id = it.id, title = it.title) },
)

internal fun QuestionAnswer.toRequestDto(): AnswerRequestDto = when (this) {
    is QuestionAnswer.Choice -> AnswerRequestDto(questionId, "choice", optionId = optionId)
    is QuestionAnswer.Text -> AnswerRequestDto(questionId, "text", text = text)
    is QuestionAnswer.Skip -> AnswerRequestDto(questionId, "skip")
}

/**
 * 질문 하나라도 id·문구가 없으면 묶음 전체를 버린다 — 하나라도 빼고 제출하면 서버가 전체를 422로 거절한다.
 * 선택지는 그것만 버린다: 고르지 못할 뿐 직접 작성·건너뛰기로 제출된다.
 */
private fun ChatTurnResponse.questionBundle(): Pair<String, List<Question>>? {
    val setId = questionSetId?.takeIf { it.isNotBlank() } ?: return null
    val mapped = questions.orEmpty().map { it.toQuestion() ?: return null }
    return mapped.takeIf { it.isNotEmpty() }?.let { setId to it }
}

private fun QuestionDto.toQuestion(): Question? {
    val questionId = id ?: return null
    val questionText = text?.takeIf { it.isNotBlank() } ?: return null
    val choices = options.orEmpty().mapNotNull { option ->
        val optionText = option.text?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
        option.id?.let { QuestionOption(it, optionText) }
    }
    return Question(questionId, questionText, choices)
}

/** 제목 없는 항목은 그 항목만 버린다 — 한 줄 때문에 스냅샷 전체를 잃지 않는다. */
private fun TaskDto.toTask(changes: MutableMap<String, ChangeType>): Task? {
    val taskTitle = title?.takeIf { it.isNotBlank() } ?: return null
    return Task(
        id = changes.recordChange(id, changeType),
        title = taskTitle,
        description = description.orEmpty(),
        remindAt = remindAt,
        estimatedMinutes = estimatedMinutes,
        plannedFor = plannedFor?.takeIf { it.toPlannedDateOrNull() != null },
        plannedTime = plannedTime?.takeIf { it.toPlannedTimeOrNull() != null },
        subtasks = subtasks.orEmpty().mapNotNull { it.toSubtask(changes) },
        scheduleCleared = scheduleCleared == true,
    )
}

private fun SubtaskDto.toSubtask(changes: MutableMap<String, ChangeType>): Subtask? {
    val subtaskTitle = title?.takeIf { it.isNotBlank() } ?: return null
    return Subtask(id = changes.recordChange(id, changeType), title = subtaskTitle)
}

/** 모르는 값은 실패가 아니다 — 결과 목록은 그대로 쓰고 분류만 포기한다. */
private fun String?.toTurnOutcome(): TurnOutcome = when (this) {
    "dumped" -> TurnOutcome.DUMPED
    "splited", "split" -> TurnOutcome.SPLIT
    "updated" -> TurnOutcome.UPDATED
    else -> TurnOutcome.UNKNOWN
}

/**
 * id가 없으면 새 항목이다 — 여기서 발급한 id가 곧 변경 맵 키라 둘을 한자리에서 만든다. 서버 changeType은
 * 무시하고 CREATED로 둔다: 그 밖의 값이면 카드에도 반영 목록에도 들지 않아 조용히 사라진다.
 */
private fun MutableMap<String, ChangeType>.recordChange(id: String?, changeType: String?): String {
    val serverId = id?.takeIf { it.isNotBlank() }
        ?: return UUID.randomUUID().toString().also { put(it, ChangeType.CREATED) }
    changeType.toChangeTypeOrNull()?.let { put(serverId, it) }
    return serverId
}

private fun String?.toChangeTypeOrNull(): ChangeType? = when (this?.lowercase()) {
    "created" -> ChangeType.CREATED
    "changed", "edited" -> ChangeType.CHANGED
    else -> null
}
