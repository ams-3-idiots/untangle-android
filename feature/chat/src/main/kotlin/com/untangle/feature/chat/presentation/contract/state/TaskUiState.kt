package com.untangle.feature.chat.presentation.contract.state

import com.untangle.feature.chat.domain.model.Task
import kotlinx.serialization.Serializable

/**
 * 카드에 실리는 할 일 — 도메인 `Task`의 직렬화 사본이다(도메인 모델에 직렬화 어노테이션을
 * 붙이지 않는다). 카드가 저장 행에 얼려지므로 payload는 직렬화 가능해야 한다.
 */
@Serializable
internal data class TaskUiState(
    val id: String,
    val title: String,
    val description: String = "",
    val estimatedMinutes: Int? = null,
    val remindAt: String? = null,
    val plannedFor: String? = null,
    val plannedTime: String? = null,
    // 저장 전 쪼개기 카드가 응답의 투두 이동을 저장 시점까지 들고 간다 — 빠지면 저장이 기존 일정을 남긴다.
    val scheduleCleared: Boolean = false,
)

internal fun Task.toUiState(): TaskUiState = TaskUiState(
    id = id,
    title = title,
    description = description,
    estimatedMinutes = estimatedMinutes,
    remindAt = remindAt,
    plannedFor = plannedFor,
    plannedTime = plannedTime,
    scheduleCleared = scheduleCleared,
)

internal fun TaskUiState.toTask(): Task = Task(
    id = id,
    title = title,
    description = description,
    remindAt = remindAt,
    estimatedMinutes = estimatedMinutes,
    plannedFor = plannedFor,
    plannedTime = plannedTime,
    scheduleCleared = scheduleCleared,
)
