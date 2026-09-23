package com.untangle.feature.todo.presentation.contract

import androidx.navigation3.runtime.NavKey
import com.untangle.core.common.base.BaseContract
import com.untangle.core.common.ui.UiText
import com.untangle.feature.todo.domain.model.HomeCardState
import com.untangle.feature.todo.domain.model.Subtask
import com.untangle.feature.todo.domain.model.Todo
import com.untangle.feature.todo.presentation.contract.state.EditSheetUiState
import com.untangle.feature.todo.presentation.contract.state.FeedbackStageUiState
import com.untangle.feature.todo.presentation.contract.state.HomeCardUiState
import com.untangle.feature.todo.presentation.contract.state.TodoHomeUiState
import com.untangle.feature.todo.presentation.contract.state.toCardUiState
import java.time.LocalTime

internal interface TodoContract {

    data class State(
        val home: TodoHomeUiState = TodoHomeUiState.Loading,
        /** 사용자가 바꾼 지금·다음과 뷰 모드. 쓰는 쪽이 직전 값을 알아야 해서 파생이 아니라 값으로 든다. */
        val cardState: HomeCardState = HomeCardState.Derived,
        val isAddSheetVisible: Boolean = false,
        val isMenuVisible: Boolean = false,
        val edit: EditSheetUiState? = null,
        val feedbackStage: FeedbackStageUiState? = null,
    ) : BaseContract.State {

        val items: List<Todo>
            get() = (home as? TodoHomeUiState.Success)?.items.orEmpty()

        /**
         * 카드 뷰가 그리는 지금·다음. 로딩과 오늘 0개 빈 상태에서는 null 이다 — 그 둘은 뷰 모드와
         * 무관하게 기존 본문을 그린다.
         */
        val card: HomeCardUiState?
            get() = (home as? TodoHomeUiState.Success)?.toCardUiState(cardState)
    }

    sealed interface Intent : BaseContract.Intent {

        data object Enter : Intent

        data class ToggleDone(val todo: Todo) : Intent

        data class EditTodo(val id: String) : Intent

        data class OpenFromReminder(val id: String) : Intent

        data object OpenAddSheet : Intent

        data object DismissSheets : Intent

        data object CloseAddSheet : Intent

        data class SubmitNewTodo(
            val title: String,
            val estimatedMinutes: Int?,
            val memo: String?,
            val remindAt: LocalTime?,
        ) : Intent

        data object OpenMenu : Intent

        data object CloseMenu : Intent

        data object OpenArchive : Intent

        data object OpenSettings : Intent

        data object OpenChatFab : Intent

        data object ConsiderAutoOpenChat : Intent

        /** 홈이 보이는 순간의 요청 판정 — 챗에서 저장된 할 일도 이 경로로 잡힌다. */
        data object CheckFeedbackDue : Intent

        data class ToggleExpand(val id: String) : Intent

        /** 홈 카드의 하위 행 체크 — 지연 커밋을 타고 바로 Room에 쓴다(시트 초안과 다른 경로). */
        data class ToggleSubtask(val subtask: Subtask) : Intent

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

        /** 확인 없이 닫는다 — 되돌릴 값이 있는지 묻는 경로는 [RequestCloseEdit]다. */
        data object CloseEdit : Intent

        data object SplitTodo : Intent

        data object StartFocusTimer : Intent

        data object DeleteFromEdit : Intent

        data class SendFeedback(val text: String) : Intent

        data object CloseFeedbackSheet : Intent
    }

    sealed interface Event : BaseContract.ReducerEvent {

        /** 홈 스트림과 덮어쓰기 스트림이 합쳐진 한 방출. 둘을 따로 받으면 한 프레임이 어긋난다. */
        data class HomeLoaded(val todos: List<Todo>, val cardState: HomeCardState) : Event

        data object AddSheetOpened : Event

        data object AddSheetClosed : Event

        data object SheetsDismissed : Event

        data object MenuOpened : Event

        data object MenuClosed : Event

        data class ExpandToggled(val id: String) : Event

        /**
         * "커밋 완료" 이벤트는 일부러 없다 — 커밋은 [HomeLoaded]의 교집합 프룬으로만 관찰한다. 별도
         * settle 이벤트를 두면 카드를 옮기는 방출 1프레임 전에 마크가 풀려 체크가 깜빡인다.
         */
        data class CompletionStarted(val id: String) : Event

        data class CompletionCancelled(val id: String) : Event

        data class EditOpened(val id: String) : Event

        data object EditClosed : Event

        data class DraftChanged(val draft: Todo) : Event

        data object DiscardPromptOpened : Event

        data object DiscardPromptClosed : Event

        /** `null` = 시트 닫힘. */
        data class FeedbackStageChanged(val stage: FeedbackStageUiState?) : Event
    }

    sealed interface SideEffect : BaseContract.SideEffect {

        data class Navigate(val key: NavKey) : SideEffect

        /** [message]는 해석 전 [UiText] — ViewModel은 리소스를 읽지 못한다. */
        data class ShowMessage(val message: UiText) : SideEffect
    }
}
