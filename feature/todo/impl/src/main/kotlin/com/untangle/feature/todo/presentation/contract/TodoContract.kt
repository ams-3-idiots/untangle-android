package com.untangle.feature.todo.presentation.contract

import com.untangle.core.common.base.BaseContract
import com.untangle.core.common.ui.UiText
import com.untangle.feature.todo.domain.model.Todo
import com.untangle.feature.todo.presentation.contract.state.EditSheetUiState
import com.untangle.feature.todo.presentation.contract.state.FeedbackStageUiState
import com.untangle.feature.todo.presentation.contract.state.TodoInboxUiState
import java.time.LocalDate
import java.time.LocalTime

internal interface TodoContract {

    data class State(
        val inbox: TodoInboxUiState = TodoInboxUiState.Loading,
        val isAddSheetVisible: Boolean = false,
        val isMenuVisible: Boolean = false,
        val isDoneHidden: Boolean = false,
        val edit: EditSheetUiState? = null,
        val feedbackStage: FeedbackStageUiState? = null,
        val swipeOpenId: String? = null,
        val dateSheetTodoId: String? = null,
        // 프로세스마다 달라 날짜 시트의 rememberSaveable 키를 가른다 — 프로세스 데스 전 초안이 다음 열림에 되살아나지 않게.
        val dateSheetKey: Long = System.nanoTime(),
        /** 실행 취소 스낵바가 떠 있거나 곧 뜰 동작. 늦게 끝난 쓰기와 닫힌 스낵바의 결과를 이 id로 지금 동작과 맞춘다. */
        val undoActionId: Long? = null,
        /** `null` = 선택 모드 아님, 빈 집합 = 선택 모드에서 고른 것 없음. */
        val selectedIds: Set<String>? = null,
        val isSelectionDateSheetVisible: Boolean = false,
        val isPushPermissionSheetVisible: Boolean = false,
    ) : BaseContract.State {

        val items: List<Todo>
            get() = (inbox as? TodoInboxUiState.Success)?.items.orEmpty()

        /** 피드백 시트·인앱 리뷰를 띄워도 되는가 — 다른 시트·메뉴·선택 위에 겹치지 않는다. */
        val isFeedbackSurfaceIdle: Boolean
            get() = feedbackStage == null && !isAddSheetVisible && !isMenuVisible &&
                edit == null && dateSheetTodoId == null && selectedIds == null &&
                !isPushPermissionSheetVisible

        val visibleItems: List<Todo>
            get() = (inbox as? TodoInboxUiState.Success)?.visibleItems(isDoneHidden).orEmpty()

        val selectionChatIds: List<String>
            get() {
                val selected = selectedIds ?: return emptyList()
                return visibleItems.filter { it.id in selected && !it.isSample }.map { it.id }
            }
    }

    sealed interface Intent : BaseContract.Intent {

        data object Enter : Intent

        data class CheckNotificationPermission(val granted: Boolean?) : Intent

        data class NotificationPermissionChanged(val granted: Boolean?) : Intent

        data class NotificationPermissionResult(val granted: Boolean) : Intent

        data object AcceptPushPermission : Intent

        data object DeclinePushPermission : Intent

        data class ToggleDone(val id: String) : Intent

        data class EditTodo(val id: String) : Intent

        data object OpenAddSheet : Intent

        data object DismissSheets : Intent

        data object CloseAddSheet : Intent

        data class SubmitNewTodo(
            val title: String,
            val estimatedMinutes: Int?,
            val memo: String?,
        ) : Intent

        data object OpenMenu : Intent

        data object CloseMenu : Intent

        data object ToggleDoneHidden : Intent

        data object NavigateToNotice : Intent

        data object NavigateToSettings : Intent

        data object OpenChat : Intent

        /** Inbox가 보이는 순간의 요청 판정 — 챗에서 저장된 할 일도 이 경로로 잡힌다. */
        data object CheckFeedbackDue : Intent

        data class ToggleExpand(val id: String) : Intent

        /** 보관함에서 끌어 놓은 뒤 활성 할 일의 순서 — 바로 Room에 쓴다. */
        data class ReorderInbox(val ids: List<String>) : Intent

        /** Inbox 카드의 하위 행 체크 — 지연 커밋을 타고 바로 Room에 쓴다(시트 초안과 다른 경로). */
        data class ToggleSubtask(val id: String) : Intent

        data class DraftTitleChanged(val title: String) : Intent

        data class DraftMemoChanged(val memo: String) : Intent

        data class DraftMinutesChanged(val minutes: Int?) : Intent

        /** 날짜 시트 확정·시작 시각 줄·날짜 시트 "없음"(셋 다 null). */
        data class DraftScheduleChanged(val day: LocalDate?, val startTime: LocalTime?, val remindBeforeMinutes: Int?) : Intent

        data class DraftReminderBeforeChanged(val minutes: Int?) : Intent

        data object DraftToggleDone : Intent

        data class DraftAddSubtask(val title: String) : Intent

        data class DraftUpdateSubtaskTitle(val id: String, val title: String) : Intent

        data class DraftToggleSubtask(val id: String) : Intent

        data class DraftDeleteSubtask(val id: String) : Intent

        data class DraftReorderSubtasks(val ids: List<String>) : Intent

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

        data class OpenSwipe(val id: String) : Intent

        data object CloseSwipe : Intent

        data class OpenDateSheet(val id: String) : Intent

        data object CloseDateSheet : Intent

        data class ConfirmDateSheet(
            val day: LocalDate,
            val startTime: LocalTime?,
            val remindBeforeMinutes: Int?,
        ) : Intent

        /** 확인 창 없이 지운다 — 수정 시트의 삭제는 [DeleteFromEdit]다. */
        data class SwipeDelete(val id: String) : Intent

        data class Undo(val actionId: Long) : Intent

        data class UndoClosed(val actionId: Long) : Intent

        data object StartSelection : Intent

        data object EndSelection : Intent

        data class ToggleSelected(val id: String) : Intent

        data object ToggleSelectAll : Intent

        data object OpenSelectionDateSheet : Intent

        data object DeleteSelected : Intent

        data object SendSelectedToChat : Intent
    }

    sealed interface Event : BaseContract.ReducerEvent {

        data class InboxLoaded(val todos: List<Todo>) : Event

        data object AddSheetOpened : Event

        data object AddSheetClosed : Event

        data object SheetsDismissed : Event

        data class PushPermissionSheetChanged(val visible: Boolean) : Event

        data object MenuOpened : Event

        data object MenuClosed : Event

        data class DoneHiddenLoaded(val hidden: Boolean) : Event

        data class ExpandToggled(val id: String) : Event

        /**
         * "커밋 완료" 이벤트는 일부러 없다 — 커밋은 [InboxLoaded]의 교집합 프룬으로만 관찰한다. 별도
         * settle 이벤트를 두면 목록이 바뀌는 방출 1프레임 전에 마크가 풀려 체크가 깜빡인다.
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

        data class SwipeOpened(val id: String) : Event

        data object SwipeClosed : Event

        data class DateSheetOpened(val id: String) : Event

        data object DateSheetClosed : Event

        data class UndoActionChanged(val actionId: Long?) : Event

        data object SelectionStarted : Event

        data object SelectionEnded : Event

        data class SelectionChanged(val ids: Set<String>) : Event

        data object SelectionDateSheetOpened : Event
    }

    sealed interface UndoMessage {

        data class Moved(val day: LocalDate, val isReminderRejected: Boolean, val count: Int) : UndoMessage

        data class Deleted(val count: Int) : UndoMessage
    }

    sealed interface SideEffect : BaseContract.SideEffect {

        data object NavigateToNotice : SideEffect

        data object NavigateToSettings : SideEffect

        sealed interface NavigateToChat : SideEffect {
            val source: String

            data class Open(override val source: String) : NavigateToChat

            data class SplitTask(val taskId: String, override val source: String) : NavigateToChat

            data class AttachTasks(val taskIds: List<String>, override val source: String) : NavigateToChat
        }

        data class NavigateToTimer(val taskId: String) : SideEffect

        /** [message]는 해석 전 [UiText] — ViewModel은 리소스를 읽지 못한다. */
        data class ShowMessage(val message: UiText) : SideEffect

        data class ShowUndo(val actionId: Long, val message: UndoMessage) : SideEffect

        /** 되돌릴 수 없게 된 동작의 실행 취소 버튼이 스낵바에 남지 않게 닫는다. */
        data object DismissUndo : SideEffect

        data object RequestNotificationPermission : SideEffect

        data object RequestInAppReview : SideEffect
    }
}
