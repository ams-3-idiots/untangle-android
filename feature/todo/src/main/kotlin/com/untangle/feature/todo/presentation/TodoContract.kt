package com.untangle.feature.todo.presentation

import androidx.navigation3.runtime.NavKey
import com.untangle.core.common.base.BaseContract
import com.untangle.core.common.ui.UiText
import com.untangle.feature.todo.domain.model.todo.Subtask
import com.untangle.feature.todo.domain.model.todo.Todo
import com.untangle.feature.todo.domain.model.todo.TodoHome

internal interface TodoContract {

    /**
     * @param editTargetId [Todo] 스냅샷이 아닌 id인 이유: [editTarget]이 매 Room 재방출마다 라이브
     *   목록에서 재해석돼 시트가 열린 채로도 하위 추가/토글이 반영된다. 목록에서 사라진 대상은 그
     *   방출에서 함께 프룬돼야 한다([TodoViewModel]) — 화면에 없는 시트가 "열린 채"로 남으면 홈이
     *   다시 컴포즈될 때 되살아난다.
     */
    data class State(
        val active: List<Todo> = emptyList(),
        val done: List<Todo> = emptyList(),
        val isLoading: Boolean = true,
        val isAddSheetOpen: Boolean = false,
        val isMenuOpen: Boolean = false,
        val collapsedIds: Set<String> = emptySet(),
        val editTargetId: String? = null,
        val completingIds: Set<String> = emptySet(),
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

        val editTarget: Todo?
            get() = editTargetId?.let { id ->
                active.firstOrNull { it.id == id } ?: done.firstOrNull { it.id == id }
            }
    }

    sealed interface Intent : BaseContract.Intent {

        data class ToggleDone(val todo: Todo) : Intent

        data class EditTodo(val id: String) : Intent

        data object OpenAddSheet : Intent

        data object CloseAddSheet : Intent

        data class SubmitNewTodo(
            val title: String,
            val estimatedMinutes: Int?,
            val memo: String?,
        ) : Intent

        data object OpenMenu : Intent

        data object CloseMenu : Intent

        data object OpenArchive : Intent

        data object OpenSettings : Intent

        data object OpenChatFab : Intent

        data object ConsiderAutoOpenChat : Intent

        data class ToggleExpand(val id: String) : Intent

        data class ToggleSubtask(val subtask: Subtask) : Intent

        data object CloseEdit : Intent

        /** 편집 필드 전체 draft를 실어야 부분 업데이트가 형제 필드를 되돌리지 않는다. */
        data class UpdateDetails(
            val id: String,
            val title: String,
            val memo: String?,
            val estimatedMinutes: Int?,
        ) : Intent

        data class AddSubtask(val title: String) : Intent

        data class UpdateSubtaskTitle(val id: String, val title: String) : Intent

        data class DeleteSubtask(val id: String) : Intent

        data class RestoreTodo(val id: String) : Intent

        data object SplitTodo : Intent

        data object ArchiveFromEdit : Intent

        data object DeleteFromEdit : Intent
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
    }

    sealed interface SideEffect : BaseContract.SideEffect {

        data class Navigate(val key: NavKey) : SideEffect

        data class ShowUndoMessage(val message: UiText, val undo: Intent) : SideEffect
    }
}
