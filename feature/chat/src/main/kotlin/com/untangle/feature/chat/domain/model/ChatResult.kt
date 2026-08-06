package com.untangle.feature.chat.domain.model

internal data class DumpResult(
    val sessionId: String?,
    val tasks: List<Task>,
    val assistantText: String,
)

/** [task] null = 서버가 단일 task를 추리지 못함(성공이되 카드 없음). */
internal data class SingleAddResult(
    val sessionId: String?,
    val task: Task?,
    val assistantText: String,
)

/**
 * [items] `null` = question turn([options] = reply chips), non-null = decompose turn(ordered steps).
 * [firstStep]은 [items]에 포함되지 않아 확정 카드가 앞에 붙여 첫 하위작업으로 담는다.
 */
internal data class DecomposeResult(
    val sessionId: String,
    val items: List<Task>?,
    val options: List<String>,
    val firstStep: Task?,
    val assistantText: String,
)

/** [nowTaskTitle] null = 추천 거절. 서버 `reorderedTaskIds`는 미사용이라 미모델링. */
internal data class SuggestResult(
    val sessionId: String?,
    val nowTaskTitle: String?,
    val nowTaskReason: String,
    val nowTaskFirstStep: String?,
    val assistantText: String,
)
