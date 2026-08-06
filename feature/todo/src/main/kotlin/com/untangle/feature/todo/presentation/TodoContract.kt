package com.untangle.feature.todo.presentation

import androidx.navigation3.runtime.NavKey
import com.untangle.core.common.base.BaseContract
import com.untangle.feature.todo.domain.model.todo.Subtask
import com.untangle.feature.todo.domain.model.todo.Todo
import com.untangle.feature.todo.domain.model.todo.TodoHome

/** "오늘 3개"는 제품 전역 규칙이라 홈은 이 상수 하나로만 센다. */
internal const val MAX_TODAY_TODOS = 3

internal interface TodoContract {

    /**
     * @param editTargetId 스냅샷이 아닌 id인 이유: [editTarget]이 매 Room 재방출마다 라이브 목록에서
     *   재해석돼 시트가 열린 채로도 하위 추가/토글이 반영된다. 프룬 계약은 [TodoViewModel] 참조.
     * @param completingIds 체크됐지만 아직 Room에 쓰지 않은 id(창 중 프로세스 데스 = 활성 유지).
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

        /**
         * 지금 홈에 **실제로 그려진** 하위작업 행 수 — `TodoCard`의 렌더 규칙(활성 + 펼침 + 미완료)을
         * 그대로 따라야 "쪼갠 뒤 화면에 늘어난 항목 수"라는 지표의 뜻이 유지된다.
         */
        val subtaskVisibleCount: Int
            get() = active
                .filter { it.id !in collapsedIds }
                .sumOf { parent -> parent.subtasks.count { !it.isDone } }

        /** 대상이 목록에서 사라지면(보관/삭제) null → 시트가 스스로 닫힌다. */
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

        /** importance는 싣지 않는다 — 저장값은 repository가 고정한다. */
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

        /** 호스트는 허용 신호만 준다 — 여는 조건 판정·1회 가드는 전부 [TodoViewModel]에 있다. */
        data object ConsiderAutoOpenChat : Intent

        data class ToggleExpand(val id: String) : Intent

        data class ToggleSubtask(val subtask: Subtask) : Intent

        data object CloseEdit : Intent

        /** 편집 필드 전체 draft를 싣는다 — 부분 업데이트는 형제 필드를 되돌린다. */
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
         * "커밋 완료" 이벤트는 일부러 없다 — 별도 settle 이벤트를 두면 카드를 옮기는 방출 1프레임
         * 전에 마크가 풀려 체크가 깜빡인다. 커밋은 [HomeLoaded]의 프룬으로만 관찰한다.
         */
        data class CompletionStarted(val id: String) : Event

        data class CompletionCancelled(val id: String) : Event

        data class EditOpened(val id: String) : Event

        data object EditClosed : Event
    }

    sealed interface SideEffect : BaseContract.SideEffect {

        data class Navigate(val key: NavKey) : SideEffect

        data class ShowMessage(val message: String) : SideEffect

        /** "실행취소" 탭 = [undo] 되쏘기 — 무엇을 되돌릴지는 방출한 쪽이 정하고 Route는 배선만 한다. */
        data class ShowUndoMessage(val message: String, val undo: Intent) : SideEffect
    }
}
