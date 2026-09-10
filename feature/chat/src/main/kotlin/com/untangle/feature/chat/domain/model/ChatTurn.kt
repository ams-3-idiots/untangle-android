package com.untangle.feature.chat.domain.model

/** [Unknown] = 서버가 준 것을 화면에 그릴 수 없는 턴 — 목록을 바꾸지 않고 말풍선만 남긴다. */
internal sealed interface ChatTurn {

    data class Chat(val message: String, val options: List<String>) : ChatTurn

    /** [tasks]는 이 턴이 반영할 항목들(순서 = 실행 순서) — 여기 없는 항목은 손대지 않는다. */
    data class Tasks(
        val outcome: TurnOutcome,
        val message: String,
        val options: List<String>,
        val tasks: List<SessionTask>,
        /** 항목·하위 단계 id → 이 턴이 만든/고친 것. 없는 id는 unchanged. 화면 변경 표시 전용이라 Room에 저장하지 않는다. */
        val changes: Map<String, ChangeType>,
    ) : ChatTurn

    data class Unknown(val message: String) : ChatTurn
}

internal enum class TurnOutcome { DUMPED, SPLIT, UNKNOWN }

/**
 * 이 턴이 **기기에 반영할** 항목. AI가 새로 제안한 것은 사용자가 카드에서 저장하기 전까지 기기에
 * 없다 — dumped는 고친 것(EDITED)만 조용히 반영하고, splited는 부모·하위 단계가 전부 카드의 초안이라
 * 아무것도 반영하지 않는다. 나머지 outcome은 받은 그대로 반영한다.
 */
internal fun ChatTurn.Tasks.appliedTasks(): List<SessionTask> = when (outcome) {
    TurnOutcome.DUMPED -> tasks.filter { changes[it.id] == ChangeType.EDITED }
    TurnOutcome.SPLIT -> emptyList()
    TurnOutcome.UNKNOWN -> tasks
}

/** "바뀌지 않음"은 [ChatTurn.Tasks.changes]에 키가 없는 것으로 표현한다. */
internal enum class ChangeType { CREATED, EDITED }

/** TODO(#309): 초안 [Task]가 지워지면 `Task`로 리네임한다. */
internal data class SessionTask(
    val id: String,
    val title: String,
    val description: String = "",
    val remindAt: String? = null,
    val estimatedMinutes: Int? = null,
    val subtasks: List<SessionSubtask> = emptyList(),
)

internal data class SessionSubtask(val id: String, val title: String)
