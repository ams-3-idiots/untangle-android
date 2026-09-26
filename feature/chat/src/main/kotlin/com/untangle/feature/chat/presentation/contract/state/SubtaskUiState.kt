package com.untangle.feature.chat.presentation.contract.state

import com.untangle.feature.chat.domain.model.Subtask
import kotlinx.serialization.Serializable

/** [isDone] = 「할 일 수정」 시트에서 완료로 체크된 단계 — 저장 시 `done` 상태로 반영된다. */
@Serializable
internal data class SubtaskUiState(val id: String, val title: String, val isDone: Boolean = false)

internal fun Subtask.toUiState(): SubtaskUiState = SubtaskUiState(id = id, title = title)
