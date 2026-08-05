package com.untangle.feature.todo.presentation

import androidx.navigation3.runtime.NavKey
import com.untangle.core.common.base.BaseContract
import com.untangle.feature.todo.domain.model.todo.Subtask
import com.untangle.feature.todo.domain.model.todo.Todo
import com.untangle.feature.todo.domain.model.todo.TodoHome

/**
 * "오늘 3개"는 제품 전역 규칙이라 이 상수 하나로만 센다. 상한에 닿으면 홈 헤더 [+]는
 * 비활성이 아니라 **사라진다**.
 */
internal const val MAX_TODAY_TODOS = 3

internal interface TodoContract {

    /**
     * @param collapsedIds 펼침이 기본이라 **접힌** 쪽을 기록한다(빈 기본값 = 전부 펼침).
     * @param completingIds 체크됐지만 아직 Room에 쓰지 않은 id — [TodoViewModel.COMPLETION_HOLD_MS]만큼
     *   유예해 카드가 내려가기 전에 완료가 보인다. 창 중 프로세스 데스 = 활성 유지.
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

        val isAtDailyCap: Boolean get() = totalCount >= MAX_TODAY_TODOS

        val isEmpty: Boolean get() = active.isEmpty() && done.isEmpty()

        /** `TodoCard`의 렌더 규칙(활성 + 펼침 + 미완료)과 반드시 같이 움직여야 하는 파생값. */
        val subtaskVisibleCount: Int
            get() = active
                .filter { it.id !in collapsedIds }
                .sumOf { parent -> parent.subtasks.count { !it.isDone } }

        /**
         * 스냅샷이 아니라 id를 들고 매 방출마다 재해석하는 이유: 시트가 열린 채로도 하위 추가·토글이
         * 반영되고, 대상이 사라지면(보관/삭제) null이 되어 시트가 스스로 닫힌다.
         */
        val editTarget: Todo?
            get() = editTargetId?.let { id ->
                active.firstOrNull { it.id == id } ?: done.firstOrNull { it.id == id }
            }
    }

    sealed interface Intent : BaseContract.Intent {

        /** 활성→완료는 지연 커밋(창 안 재탭 = 취소), 완료 해제는 즉시 — 정정을 기다리게 하지 않는다. */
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

        /**
         * 호스트는 "지금 띄워도 되는 상황인가"만 신호하고, 여는 조건 판정·프로세스당 1회 가드는
         * 전부 [TodoViewModel]에 있다.
         */
        data object ConsiderAutoOpenChat : Intent

        data class ToggleExpand(val id: String) : Intent

        data class ToggleSubtask(val subtask: Subtask) : Intent

        data object CloseEdit : Intent

        /** 전체 draft를 싣는 이유: 부분 업데이트가 형제 필드를 되돌리지 않게. */
        data class UpdateDetails(
            val id: String,
            val title: String,
            val memo: String?,
            val estimatedMinutes: Int?,
        ) : Intent

        data class AddSubtask(val title: String) : Intent

        data class UpdateSubtaskTitle(val id: String, val title: String) : Intent

        /** 부모 삭제와 달리 확인 다이얼로그가 없다 — 한 줄짜리 스텝이라 되돌리기 비용이 낮다. */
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
         * "커밋 완료" 이벤트는 일부러 없다 — 커밋은 [HomeLoaded]의 교집합 프룬으로만 관찰한다.
         * 별도 settle 이벤트를 두면 카드를 옮기는 방출 1프레임 전에 마크가 풀려 체크가 깜빡인다.
         */
        data class CompletionStarted(val id: String) : Event

        data class CompletionCancelled(val id: String) : Event

        data class EditOpened(val id: String) : Event

        data object EditClosed : Event
    }

    sealed interface SideEffect : BaseContract.SideEffect {

        data class Navigate(val key: NavKey) : SideEffect

        data class ShowMessage(val message: String) : SideEffect

        /** [undo]에 역연산을 데이터로 실어, Route는 "실행취소" 탭 시 되쏘기만 한다. */
        data class ShowUndoMessage(val message: String, val undo: Intent) : SideEffect
    }
}
