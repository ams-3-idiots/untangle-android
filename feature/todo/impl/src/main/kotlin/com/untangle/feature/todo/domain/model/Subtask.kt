package com.untangle.feature.todo.domain.model

import java.time.Instant

/**
 * `compose-stability.conf`가 stable로 선언한다 — 가변 필드를 더하면 홈 카드가 바뀐 값을 그리지 않는다.
 *
 * 의도적으로 lean하다(중요도·중첩 없음) — 하위작업은 체크오프 스텝이고, 별도 값 타입이라
 * 재귀적 [Todo] 형상을 피한다.
 *
 * @param estimatedMinutes AI 쪼개기가 채운 값을 **표시만** 한다 — 하위 행에는 편집 경로가 없고,
 *   사용자가 직접 추가한 하위작업은 null이다.
 */
internal data class Subtask(
    val id: String,
    val title: String,
    val isDone: Boolean,
    val parentId: String,
    val estimatedMinutes: Int?,
    val focusedSeconds: Int = 0,
    val completedAt: Instant? = null,
)
