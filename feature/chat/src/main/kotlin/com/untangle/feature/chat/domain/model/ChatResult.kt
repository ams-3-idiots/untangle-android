package com.untangle.feature.chat.domain.model

/**
 * Domain results of the four AI co-planning flows — transport-free (DTO/예외 번역은 `data/`에서
 * 종료). Each carries the server `sessionId` so a follow-up call can reference it, plus the
 * `assistantText` bubble copy.
 */

/** 생각쏟아내기 (BrainDump) 결과. [tasks] may be empty — still a success ([assistantText]만, 카드 없음). */
internal data class DumpResult(
    val sessionId: String?,
    val tasks: List<Task>,
    val assistantText: String,
)

/** 빠른추가 (QuickAdd) 결과. [task] null = 서버가 단일 task를 추리지 못함(성공이되 카드 없음). */
internal data class SingleAddResult(
    val sessionId: String?,
    val task: Task?,
    val assistantText: String,
)

/**
 * 쪼개기 (Split) 결과 — [items] `null` = **question turn**([options] = reply chips), non-null =
 * **decompose turn**(ordered steps; [firstStep]은 별도로 실려 확정 카드가 [items] 앞에 붙여 첫
 * 하위작업으로 담는다). [sessionId] always present — decompose owns the session it created.
 */
internal data class DecomposeResult(
    val sessionId: String,
    val items: List<Task>?,
    val options: List<String>,
    val firstStep: Task?,
    val assistantText: String,
)

/** 지금뭐하지 (WhatNow) 결과. [nowTaskTitle] null = 추천 거절; `reorderedTaskIds`는 미사용이라 미모델링. */
internal data class SuggestResult(
    val sessionId: String?,
    val nowTaskTitle: String?,
    val nowTaskReason: String,
    val nowTaskFirstStep: String?,
    val assistantText: String,
)
