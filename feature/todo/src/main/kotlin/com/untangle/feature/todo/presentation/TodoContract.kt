package com.untangle.feature.todo.presentation

import androidx.navigation3.runtime.NavKey
import com.untangle.core.common.base.BaseContract
import com.untangle.feature.todo.domain.model.todo.Subtask
import com.untangle.feature.todo.domain.model.todo.Todo
import com.untangle.feature.todo.domain.model.todo.TodoHome

/**
 * 하루에 배정할 수 있는 최상위 할 일 수 상한 — "오늘 3개"는 제품 전역 규칙이라 이 상수 하나로만 센다.
 * 상한에 닿으면 홈 헤더 [+]는 비활성이 아니라 **사라진다**(오늘 몫이 다 찼다는 사실이 화면에 드러나게).
 */
internal const val MAX_TODAY_TODOS = 3

internal interface TodoContract {

    /**
     * @param collapsedIds 하위 목록이 **접힌** 카드 id — 빈 기본값 = 전부 펼침(디자인 기본), chevron은
     *   기본에서의 이탈만 기록한다. presentation 전용.
     * @param editTargetId 편집 시트 대상 id — [Todo] 스냅샷이 아닌 id인 이유: [editTarget]이 매 Room
     *   재방출마다 라이브 목록에서 재해석돼 시트가 열린 채로도 하위 추가/토글이 반영된다. 목록에서
     *   사라진 대상은 그 방출에서 함께 프룬돼([TodoViewModel]) 파생값과 어긋나지 않는다 — 화면에 없는
     *   시트가 "열린 채"로 남으면 홈이 다시 컴포즈될 때 되살아난다.
     * @param completingIds 체크됐지만 아직 Room에 쓰지 않은 id — [TodoViewModel.COMPLETION_HOLD_MS]만큼
     *   유예해 카드가 내려가기 전에 완료가 보인다. presentation 전용(창 중 프로세스 데스 = 활성 유지).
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

        /** 홈 flat 리스트 — [active](DAO 중요도 정렬 그대로) 뒤에 [done]. 보관은 홈에 없다(보관함 화면). */
        val items: List<Todo> get() = active + done

        val completedCount: Int get() = done.size

        val totalCount: Int get() = items.size

        /** 헤더 [+]를 감추는 유일한 판정 지점 — [totalCount]가 이미 "오늘 배정분"이라 새 상태·쿼리가 없다. */
        val isAtDailyCap: Boolean get() = totalCount >= MAX_TODAY_TODOS

        val isEmpty: Boolean get() = active.isEmpty() && done.isEmpty()

        /**
         * 지금 홈에 실제로 그려진 하위작업 행 수 — 카드는 **활성 + 펼침** 상태에서 **미완료** 자식만
         * 나열한다(`TodoCard` 3분기). 렌더 규칙을 그대로 따라야 "쪼갠 뒤 화면에 늘어난 항목 수"라는
         * 뜻이 유지되므로 여기서 파생한다.
         */
        val subtaskVisibleCount: Int
            get() = active
                .filter { it.id !in collapsedIds }
                .sumOf { parent -> parent.subtasks.count { !it.isDone } }

        /**
         * [editTargetId]를 라이브 목록에서 재해석한 편집 대상 — 시트 안 체크 토글로 할 일↔완료를
         * 오가도 따라간다. 대상이 사라지면(보관/삭제) null → 시트가 스스로 닫힌다.
         */
        val editTarget: Todo?
            get() = editTargetId?.let { id ->
                active.firstOrNull { it.id == id } ?: done.firstOrNull { it.id == id }
            }
    }

    sealed interface Intent : BaseContract.Intent {

        /**
         * 체크서클 탭 — ACTIVE↔DONE. 활성→완료는 지연 커밋([State.completingIds] 마크 후 유예 뒤 쓰기,
         * 창 안 재탭 = 취소), 완료 해제는 즉시(정정을 기다리게 하지 않는다).
         */
        data class ToggleDone(val todo: Todo) : Intent

        data class EditTodo(val id: String) : Intent

        data object OpenAddSheet : Intent

        data object CloseAddSheet : Intent

        /** 추가 시트 제출 — 즉시 insert 후 시트 닫힘. importance는 싣지 않는다 — 저장값은 repository가 고정. */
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
         * 챗 자동 오픈 후보 상황 갱신 — 호스트는 허용 신호만 주고(온보딩 챗·회고가 덮고 있으면 안 준다),
         * 여는 조건 판정·프로세스당 1회 가드는 전부 [TodoViewModel]에 있다(UI 없이 테스트 가능하게).
         */
        data object ConsiderAutoOpenChat : Intent

        data class ToggleExpand(val id: String) : Intent

        data class ToggleSubtask(val subtask: Subtask) : Intent

        data object CloseEdit : Intent

        /** 편집 시트 필드 변경 — 즉시 저장. 편집 필드 전체 draft를 실어 부분 업데이트가 형제 필드를 되돌리지 않게 한다. */
        data class UpdateDetails(
            val id: String,
            val title: String,
            val memo: String?,
            val estimatedMinutes: Int?,
        ) : Intent

        data class AddSubtask(val title: String) : Intent

        /** 하위 행 인라인 제목 편집 커밋 — title만 쓰는 좁은 write(다른 필드 불변). 빈 제목은 ViewModel이 무시한다. */
        data class UpdateSubtaskTitle(val id: String, val title: String) : Intent

        /** 하위 행 삭제 — 확인 다이얼로그 없음(한 줄짜리 체크오프 스텝이라 되돌리기 비용이 낮다; 부모 삭제는 확인 유지). */
        data class DeleteSubtask(val id: String) : Intent

        /** 보관 실행취소 — 버튼 없음: [SideEffect.ShowUndoMessage]에 실려 스낵바 "실행취소" 탭 시 Route가 되쏜다. */
        data class RestoreTodo(val id: String) : Intent

        data object SplitTodo : Intent

        data object ArchiveFromEdit : Intent

        data object DeleteFromEdit : Intent
    }

    /** Reducer events — reduce가 다음 [State]로 접는 과거형 사실(명령 아님). 상태 변이는 dispatch 경유가 유일하다. */
    sealed interface Event : BaseContract.ReducerEvent {

        data class HomeLoaded(val home: TodoHome) : Event

        data object AddSheetOpened : Event

        data object AddSheetClosed : Event

        data object MenuOpened : Event

        data object MenuClosed : Event

        data class ExpandToggled(val id: String) : Event

        /**
         * 지연 커밋 시작 — "커밋 완료" 이벤트는 일부러 없다: 커밋은 [HomeLoaded]의 교집합 프룬으로만
         * 관찰한다. 별도 settle 이벤트를 두면 카드를 옮기는 방출 1프레임 전에 마크가 풀려 체크가 깜빡인다.
         */
        data class CompletionStarted(val id: String) : Event

        data class CompletionCancelled(val id: String) : Event

        data class EditOpened(val id: String) : Event

        data object EditClosed : Event
    }

    sealed interface SideEffect : BaseContract.SideEffect {

        /** 호스트에 이동 요청 — 중립 core:navigation [NavKey]만 싣는다(다른 피처 타입 참조 금지). */
        data class Navigate(val key: NavKey) : SideEffect

        /** 단발 스낵바 — app 소유 host로 hoist(액션 버튼 없음). */
        data class ShowMessage(val message: String) : SideEffect

        /**
         * 실행취소 스낵바 — [undo]에 역연산 Intent를 데이터로 싣는다: "무엇을 되돌리는가"는 방출한
         * ViewModel이 결정하고 Route는 배선만 한다("실행취소" 탭 = [undo] 되쏘기).
         */
        data class ShowUndoMessage(val message: String, val undo: Intent) : SideEffect
    }
}
