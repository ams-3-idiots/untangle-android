package com.untangle.feature.todo.domain.model.todo

/**
 * 부모 [Todo]의 자식 행 — 의도적으로 lean(중요도·중첩 없음): 하위작업은 체크오프 스텝이고, 별도 값
 * 타입이라 재귀적 [Todo] 형상을 피한다.
 *
 * @param parentId 소유 부모 id — UseCase가 flat 하위 스트림을 `groupBy`로 부모에 붙이는 데 쓴다.
 * @param estimatedMinutes 이 단계의 예상 시간(분), 없으면 null. AI 쪼개기가 채워 저장한 값을 **표시만**
 *   한다 — 하위 행에는 편집 경로가 없고, 사용자가 직접 추가한 하위작업은 null로 들어간다.
 */
internal data class Subtask(
    val id: String,
    val title: String,
    val isDone: Boolean,
    val parentId: String,
    val estimatedMinutes: Int? = null,
)
