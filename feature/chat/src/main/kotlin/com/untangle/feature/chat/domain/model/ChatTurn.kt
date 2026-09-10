package com.untangle.feature.chat.domain.model

/** [Unknown] = 서버가 준 것을 화면에 그릴 수 없는 턴 — 목록을 바꾸지 않고 말풍선만 남긴다. */
internal sealed interface ChatTurn {

    data class Chat(val message: String, val options: List<String>) : ChatTurn

    /** [tasks]는 변경 후 전체 스냅샷(순서 = 실행 순서)이라 빈 목록은 "전부 삭제"라는 뜻이다. */
    data class Tasks(
        val outcome: TurnOutcome,
        val message: String,
        val options: List<String>,
        val tasks: List<SessionTask>,
    ) : ChatTurn

    data class Unknown(val message: String) : ChatTurn
}

internal enum class TurnOutcome { DUMPED, SPLIT, UNKNOWN }

internal enum class ChangeType { CREATED, EDITED, UNCHANGED }

internal data class SessionTask(
    val id: String,
    val title: String,
    val description: String,
    val remindAt: String?,
    val estimatedMinutes: Int?,
    val changeType: ChangeType,
    val subtasks: List<SessionSubtask>,
)

internal data class SessionSubtask(
    val id: String,
    val title: String,
    val changeType: ChangeType,
)

internal data class SessionTaskInput(
    val id: String,
    val title: String,
    val description: String = "",
    val remindAt: String? = null,
    val estimatedMinutes: Int? = null,
    val subtasks: List<SessionSubtaskInput> = emptyList(),
)

internal data class SessionSubtaskInput(
    val id: String,
    val title: String,
)
