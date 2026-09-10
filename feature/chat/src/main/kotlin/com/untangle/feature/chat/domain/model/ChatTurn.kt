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
        /** 항목·하위 단계 id → 이 턴이 만든/고친 것. 없는 id는 unchanged. 화면 변경 표시 전용이라 Room에 저장하지 않는다. */
        val changes: Map<String, ChangeType>,
    ) : ChatTurn

    data class Unknown(val message: String) : ChatTurn
}

internal enum class TurnOutcome { DUMPED, SPLIT, UNKNOWN }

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
