package com.untangle.feature.todo.presentation.contract

import androidx.navigation3.runtime.NavKey
import com.untangle.core.common.base.BaseContract
import com.untangle.core.common.ui.UiText
import com.untangle.feature.todo.domain.model.todo.Subtask
import com.untangle.feature.todo.domain.model.todo.Todo
import com.untangle.feature.todo.domain.model.todo.TodoEditDraft
import com.untangle.feature.todo.domain.model.todo.TodoHome
import com.untangle.feature.todo.domain.model.todo.toEditDraft
import java.time.LocalTime

/** 피드백 요청 시트의 장면. `null`(State)이 닫힘이라 여기엔 닫힘 값이 없다. */
internal enum class FeedbackStage { Ask, Sending, Done }

internal interface TodoContract {

    /**
     * @param editTargetId 목록에서 사라진 대상은 그 방출에서 함께 프룬돼야 한다([TodoViewModel]) —
     *   화면에 없는 시트가 "열린 채"로 남으면 홈이 다시 컴포즈될 때 되살아난다.
     * @param editOrigin 시트를 열 때 뜬 스냅샷이자 커밋 비교 기준 — 라이브 목록으로 재해석하면
     *   Room 재방출이 편집 중인 초안을 덮는다.
     * @param editDraft 수정 시트가 그리는 값. `null`이면 시트가 닫혀 있다.
     */
    data class State(
        val active: List<Todo> = emptyList(),
        val done: List<Todo> = emptyList(),
        val isLoading: Boolean = true,
        val isAddSheetVisible: Boolean = false,
        val isMenuVisible: Boolean = false,
        val collapsedIds: Set<String> = emptySet(),
        val editTargetId: String? = null,
        val editOrigin: Todo? = null,
        val editDraft: TodoEditDraft? = null,
        val isDiscardPromptOpen: Boolean = false,
        val completingIds: Set<String> = emptySet(),
        val feedbackStage: FeedbackStage? = null,
    ) : BaseContract.State {

        val items: List<Todo> get() = active + done

        val completedCount: Int get() = done.size

        val totalCount: Int get() = items.size

        val isEmpty: Boolean get() = active.isEmpty() && done.isEmpty()

        /**
         * `TodoCard`의 렌더 규칙(활성 + 펼침 + 미완료 자식)을 그대로 따라야 "화면에 보이는 하위 행 수"라는
         * 뜻이 유지된다 — 카드 렌더가 바뀌면 여기도 함께 바꾼다.
         */
        val subtaskVisibleCount: Int
            get() = active
                .filter { it.id !in collapsedIds }
                .sumOf { parent -> parent.subtasks.count { !it.isDone } }

        /** 취소 확인 다이얼로그를 띄울지의 유일한 판정 — 되돌릴 것이 없으면 묻지 않는다. */
        val isEditDirty: Boolean
            get() = editDraft != null && editDraft != editOrigin?.toEditDraft()
    }

    sealed interface Intent : BaseContract.Intent {

        data class ToggleDone(val todo: Todo) : Intent

        data class EditTodo(val id: String) : Intent

        data class OpenFromReminder(val id: String) : Intent

        data object OpenAddSheet : Intent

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
        data object ConsiderFeedbackPrompt : Intent

        data class ToggleExpand(val id: String) : Intent

        /** 홈 카드의 하위 행 체크 — 지연 커밋을 타고 바로 Room에 쓴다(시트 초안과 다른 경로). */
        data class ToggleSubtask(val subtask: Subtask) : Intent

        data class DraftTitleChanged(val title: String) : Intent

        data class DraftMemoChanged(val memo: String) : Intent

        data class DraftMinutesChanged(val minutes: Int?) : Intent

        data class DraftReminderChanged(val at: LocalTime?) : Intent

        data object DraftToggleDone : Intent

        data class DraftAddSubtask(val title: String) : Intent

        data class DraftUpdateSubtaskTitle(val localKey: String, val title: String) : Intent

        data class DraftToggleSubtask(val localKey: String) : Intent

        data class DraftDeleteSubtask(val localKey: String) : Intent

        data object SaveEdit : Intent

        data object RequestCloseEdit : Intent

        data object ConfirmDiscard : Intent

        data object DismissDiscardPrompt : Intent

        /** 확인 없이 닫는다 — 되돌릴 값이 있는지 묻는 경로는 [RequestCloseEdit]다. */
        data object CloseEdit : Intent

        data object SplitTodo : Intent

        data object DeleteFromEdit : Intent

        data class SendFeedback(val text: String) : Intent

        data object CloseFeedbackSheet : Intent
    }

    sealed interface Event : BaseContract.ReducerEvent {

        data class HomeLoaded(val home: TodoHome) : Event

        data object AddSheetOpened : Event

        data object AddSheetClosed : Event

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

        data class DraftChanged(val draft: TodoEditDraft) : Event

        data object DiscardPromptOpened : Event

        data object DiscardPromptClosed : Event

        /** `null` = 시트 닫힘. */
        data class FeedbackStageChanged(val stage: FeedbackStage?) : Event
    }

    sealed interface SideEffect : BaseContract.SideEffect {

        data class Navigate(val key: NavKey) : SideEffect

        /** [message]는 해석 전 [UiText] — ViewModel은 리소스를 읽지 못한다. */
        data class ShowMessage(val message: UiText) : SideEffect
    }
}
