package com.untangle.feature.chat.data.remote.dto

import com.untangle.feature.chat.domain.model.Briefing
import com.untangle.feature.chat.domain.model.ChangeType
import com.untangle.feature.chat.domain.model.ChatResponse
import com.untangle.feature.chat.domain.model.ChatResponseType
import com.untangle.feature.chat.domain.model.ProposalChange
import com.untangle.feature.chat.domain.model.ProposalResult
import com.untangle.feature.chat.domain.model.ProposalType
import com.untangle.feature.chat.domain.model.Question
import com.untangle.feature.chat.domain.model.QuestionAnswer
import com.untangle.feature.chat.domain.model.QuestionOption
import com.untangle.feature.chat.domain.model.Subtask
import com.untangle.feature.chat.domain.model.Task
import com.untangle.feature.chat.domain.model.TaskProposal
import com.untangle.feature.chat.domain.model.TurnOutcome
import com.untangle.feature.chat.domain.model.toPlannedDateOrNull
import com.untangle.feature.chat.domain.model.toPlannedTimeOrNull
import java.util.UUID

/**
 * 턴 종류는 [ChatResponseDto.type]만 본다 — 다른 필드 유무로 추론하면 서버가 새 종류를 추가할 때
 * 엉뚱한 화면이 그려진다. `tasks`가 `null`인 `tasks` 턴은 [ChatResponse.Unknown]이다: 목록을 바꾸겠다면서
 * 목록이 없는 응답은 그릴 것이 없다(빈 배열은 "반영할 항목 없음"이라 그대로 통과한다).
 */
internal fun ChatResponseDto.toChatResponse(): ChatResponse {
    val responseType = when (type) {
        "chat" -> ChatResponseType.CHAT
        "question" -> ChatResponseType.QUESTION
        "tasks" -> ChatResponseType.TASKS
        "proposal" -> ChatResponseType.PROPOSAL
        else -> ChatResponseType.UNKNOWN
    }
    val briefing = briefing?.toBriefing()
    // 묶음이 있으면 최상위 options는 버린다 — 같은 턴에 선택지 패널과 질문 묶음을 함께 그리지 않는다.
    val bundle = if (type == "chat") questionBundle() else null
    // 서버가 도입 문장 없이 묶음만 보내기도 한다(계약 위반) — 묶음은 패널이 그리므로 빈 문장으로 받는다.
    if (bundle != null && message.isNullOrBlank()) {
        return ChatResponse.Chat("", emptyList(), bundle.second, bundle.first, briefing)
    }
    // 빈 말풍선 방지 — 그릴 문장이 없으면 종류를 따지지 않는다.
    val text = message?.takeIf { it.isNotBlank() }
        ?: return ChatResponse.Unknown(message.orEmpty(), responseType, briefing)
    return when (type) {
        "chat" ->
            if (bundle == null) ChatResponse.Chat(text, options.orEmpty(), briefing = briefing)
            else ChatResponse.Chat(text, emptyList(), bundle.second, bundle.first, briefing)
        "tasks" -> {
            val dtos = tasks ?: return ChatResponse.Unknown(text, responseType, briefing)
            val changes = mutableMapOf<String, ChangeType>()
            val mapped = dtos.mapNotNull { it.toTask(changes) }
            if (dtos.isNotEmpty() && mapped.isEmpty()) return ChatResponse.Unknown(text, responseType, briefing)
            ChatResponse.Tasks(outcome.toTurnOutcome(), text, options.orEmpty(), mapped, changes, briefing)
        }
        "proposal" -> ChatResponse.Proposal(text, proposals.orEmpty().mapNotNull { it.toProposal() }, briefing)
        else -> ChatResponse.Unknown(text, responseType, briefing)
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

internal fun ProposalResult.toRequestDto(): ProposalResultRequestDto = when (this) {
    is ProposalResult.Applied -> ProposalResultRequestDto(proposalId, "accepted", "applied", appliedItemId = appliedItemId)
    is ProposalResult.Failed -> ProposalResultRequestDto(proposalId, "accepted", "failed", applyErrorCode = errorCode)
    is ProposalResult.Rejected -> ProposalResultRequestDto(proposalId, "rejected")
}

internal fun QuestionAnswer.toRequestDto(): AnswerRequestDto = when (this) {
    is QuestionAnswer.Choice -> AnswerRequestDto(questionId, "choice", optionId = optionId)
    is QuestionAnswer.Text -> AnswerRequestDto(questionId, "text", text = text)
    is QuestionAnswer.Skip -> AnswerRequestDto(questionId, "skip")
}

/**
 * 질문 하나라도 id·문구가 없으면 묶음 전체를 버린다 — 하나라도 빼고 제출하면 서버가 전체를 422로 거절한다.
 * 선택지는 그것만 버린다: 고르지 못할 뿐 직접 작성·건너뛰기로 제출된다.
 */
private fun ChatResponseDto.questionBundle(): Pair<String, List<Question>>? {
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

/**
 * 읽을 수 없는 카드는 그 카드만 버린다(id·모르는 종류·종류에 맞는 항목이 없음) — 결과를 보낼 수도, 반영할 수도 없다.
 * 변경 맵은 카드마다 따로다: 같은 항목이 여러 카드에 오면 한 맵에서 서로의 강조를 덮는다.
 */
private fun ProposalDto.toProposal(): TaskProposal? {
    val id = proposalId?.takeIf { it.isNotBlank() } ?: return null
    val proposalType = ProposalType.entries.find { it.wire == this.proposalType } ?: return null
    val change = when (changeType) {
        "created" -> ProposalChange.CREATED
        "changed" -> ProposalChange.CHANGED
        "deleted" -> ProposalChange.DELETED
        else -> return null
    }.takeIf { it == proposalType.change } ?: return null
    val changes = mutableMapOf<String, ChangeType>()
    // before는 기기에 있는 항목이라 id가 없으면 가리킬 대상이 없다 — 발급하지 않는다.
    val beforeTask = before?.takeIf { !it.id.isNullOrBlank() }?.toTask(mutableMapOf())
    val afterTask = after?.toTask(changes)
    val complete = when (change) {
        ProposalChange.CREATED -> afterTask != null
        ProposalChange.CHANGED -> beforeTask != null && afterTask?.id == beforeTask.id
        ProposalChange.DELETED -> beforeTask != null
    }
    if (!complete) return null
    return TaskProposal(
        id = id,
        type = proposalType,
        change = change,
        before = beforeTask.takeUnless { change == ProposalChange.CREATED },
        after = afterTask.takeUnless { change == ProposalChange.DELETED },
        changes = changes,
    )
}

private fun BriefingDto.toBriefing(): Briefing {
    val plans = plans.orEmpty().mapNotNull { it.toTask(mutableMapOf()) }
    val todos = todos.orEmpty().mapNotNull { it.toTask(mutableMapOf()) }
    return Briefing(
        date = date?.takeIf { it.toPlannedDateOrNull() != null },
        plans = plans,
        todos = todos,
        planCount = planCount ?: plans.size,
        todoCount = todoCount ?: todos.size,
    )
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
        isCompleted = isCompleted == true,
    )
}

private fun SubtaskDto.toSubtask(changes: MutableMap<String, ChangeType>): Subtask? {
    val subtaskTitle = title?.takeIf { it.isNotBlank() } ?: return null
    return Subtask(id = changes.recordChange(id, changeType), title = subtaskTitle, isCompleted = isCompleted == true)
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
