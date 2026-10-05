package com.untangle.feature.todo.presentation.edit

import androidx.navigation3.runtime.NavKey
import com.untangle.core.common.base.BaseContract
import com.untangle.core.common.ui.UiText
import com.untangle.feature.todo.domain.model.Todo
import com.untangle.feature.todo.presentation.contract.state.EditSheetUiState
import java.time.LocalTime

internal interface EditTodoContract {

    data class State(
        val edit: EditSheetUiState? = null,
    ) : BaseContract.State

    sealed interface Intent : BaseContract.Intent {

        data class Open(val id: String) : Intent

        /** 호스트의 id가 이미 비어 상태만 비운다 — 저장·확인·[SideEffect.Dismissed] 없이 초안을 버린다. 사용자의 닫기는 [RequestCloseEdit]다. */
        data object Close : Intent

        data class DraftTitleChanged(val title: String) : Intent

        data class DraftMemoChanged(val memo: String) : Intent

        data class DraftMinutesChanged(val minutes: Int?) : Intent

        data class DraftReminderChanged(val at: LocalTime?) : Intent

        data object DraftToggleDone : Intent

        data class DraftAddSubtask(val title: String) : Intent

        data class DraftUpdateSubtaskTitle(val id: String, val title: String) : Intent

        data class DraftToggleSubtask(val id: String) : Intent

        data class DraftDeleteSubtask(val id: String) : Intent

        data object SaveEdit : Intent

        data object RequestCloseEdit : Intent

        data object ConfirmDiscard : Intent

        data object DismissDiscardPrompt : Intent

        data object SplitTodo : Intent

        data object StartFocusTimer : Intent

        data object DeleteFromEdit : Intent
    }

    sealed interface Event : BaseContract.ReducerEvent {

        data class Opened(val todo: Todo) : Event

        data object Closed : Event

        data class DraftChanged(val draft: Todo) : Event

        data object DiscardPromptOpened : Event

        data object DiscardPromptClosed : Event
    }

    sealed interface SideEffect : BaseContract.SideEffect {

        data class Navigate(val key: NavKey) : SideEffect

        data class ShowMessage(val message: UiText) : SideEffect

        /** 시트가 닫혔거나 열 대상이 없다 — 호스트가 자기 쪽의 열린 id를 비운다. */
        data object Dismissed : SideEffect
    }
}
