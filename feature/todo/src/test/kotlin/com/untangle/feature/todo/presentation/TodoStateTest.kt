package com.untangle.feature.todo.presentation

import com.google.common.truth.Truth.assertThat
import com.untangle.feature.todo.domain.model.todo.Importance
import com.untangle.feature.todo.domain.model.todo.SubtaskDraft
import com.untangle.feature.todo.domain.model.todo.toEditDraft
import com.untangle.feature.todo.subtask
import com.untangle.feature.todo.todo
import com.untangle.feature.todo.todoState
import org.junit.Test

class TodoStateTest {

    @Test
    fun items_appendsDoneAfterActive() {
        val active1 = todo(id = "a1")
        val active2 = todo(id = "a2")
        val done1 = todo(id = "d1")
        val state = todoState(active = listOf(active1, active2), done = listOf(done1))

        assertThat(state.items).containsExactly(active1, active2, done1).inOrder()
    }

    @Test
    fun items_preserveDaoImportanceOrderOfActive() {
        // DAO가 중요도 high→low로 넘겨준 순서를 flat 리스트가 다시 정렬하면 안 된다.
        val high = todo(id = "h", importance = Importance.HIGH)
        val medium = todo(id = "m", importance = Importance.MEDIUM)
        val low = todo(id = "l", importance = Importance.LOW)
        val state = todoState(active = listOf(high, medium, low), done = listOf(todo(id = "d")))

        assertThat(state.items.take(3)).containsExactly(high, medium, low).inOrder()
    }

    @Test
    fun items_emptyWhenNothingLoaded() {
        assertThat(todoState().items).isEmpty()
    }

    @Test
    fun items_onlyDone_isJustDone() {
        val done1 = todo(id = "d1")
        assertThat(todoState(done = listOf(done1)).items).containsExactly(done1)
    }

    @Test
    fun counts_completedIsDoneSize_totalIsBothSections() {
        val state = todoState(
            active = listOf(todo(id = "a1"), todo(id = "a2"), todo(id = "a3")),
            done = listOf(todo(id = "d1"), todo(id = "d2")),
        )

        assertThat(state.completedCount).isEqualTo(2)
        assertThat(state.totalCount).isEqualTo(5)
    }

    @Test
    fun counts_zeroWhenEmpty() {
        val state = todoState()
        assertThat(state.completedCount).isEqualTo(0)
        assertThat(state.totalCount).isEqualTo(0)
    }

    @Test
    fun counts_allDone_completedEqualsTotal() {
        val state = todoState(done = listOf(todo(id = "d1"), todo(id = "d2")))
        assertThat(state.completedCount).isEqualTo(2)
        assertThat(state.totalCount).isEqualTo(2)
    }

    @Test
    fun counts_noneDone_completedIsZero() {
        val state = todoState(active = listOf(todo(id = "a1"), todo(id = "a2")))
        assertThat(state.completedCount).isEqualTo(0)
        assertThat(state.totalCount).isEqualTo(2)
    }

    @Test
    fun isEmpty_trueWhenBothSectionsEmpty() {
        assertThat(todoState(active = emptyList(), done = emptyList()).isEmpty).isTrue()
    }

    @Test
    fun isEmpty_falseWhenActiveHasItems() {
        assertThat(todoState(active = listOf(todo(id = "a"))).isEmpty).isFalse()
    }

    @Test
    fun isEmpty_falseWhenOnlyDoneHasItems() {
        assertThat(todoState(done = listOf(todo(id = "d"))).isEmpty).isFalse()
    }

    @Test
    fun isEditDirty_falseWhenNoSheetIsOpen() {
        assertThat(todoState(active = listOf(todo(id = "a"))).isEditDirty).isFalse()
    }

    @Test
    fun isEditDirty_falseWhenTheDraftStillMatchesTheSnapshot() {
        // 아무 것도 고치지 않고 닫으면 확인 다이얼로그 없이 닫혀야 한다.
        val origin = todo(id = "a1", memo = null, subtasks = listOf(subtask(id = "s1", parentId = "a1")))
        val state = todoState(
            active = listOf(origin),
            editTargetId = "a1",
            editOrigin = origin,
            editDraft = origin.toEditDraft(),
        )

        assertThat(state.isEditDirty).isFalse()
    }

    @Test
    fun isEditDirty_trueWhenAnyDraftFieldMoved() {
        val origin = todo(id = "a1")
        val state = todoState(
            active = listOf(origin),
            editTargetId = "a1",
            editOrigin = origin,
            editDraft = origin.toEditDraft().copy(title = "다른 제목"),
        )

        assertThat(state.isEditDirty).isTrue()
    }

    @Test
    fun isEditDirty_trueWhenASubtaskRowWasAdded() {
        val origin = todo(id = "a1")
        val draft = origin.toEditDraft()
        val state = todoState(
            active = listOf(origin),
            editTargetId = "a1",
            editOrigin = origin,
            editDraft = draft.copy(
                subtasks = draft.subtasks +
                    SubtaskDraft(localKey = "k1", remoteId = null, title = "새 단계", isDone = false),
            ),
        )

        assertThat(state.isEditDirty).isTrue()
    }

    @Test
    fun isEditDirty_falseWhenAnEmptyMemoIsDrawnAsAnEmptyString() {
        // 저장값 null과 입력 필드의 ""은 같은 뜻이라 "비어 있던 메모를 열어만 봤다"가 변경이 아니다.
        val origin = todo(id = "a1", memo = null)
        val state = todoState(
            active = listOf(origin),
            editTargetId = "a1",
            editOrigin = origin,
            editDraft = origin.toEditDraft().copy(memo = ""),
        )

        assertThat(state.isEditDirty).isFalse()
    }

    @Test
    fun subtaskVisibleCount_countsOnlyPendingRowsOfExpandedActiveCards() {
        val expanded = todo(
            id = "a1",
            subtasks = listOf(
                subtask(id = "s1", parentId = "a1"),
                subtask(id = "s2", parentId = "a1", isDone = true),
                subtask(id = "s3", parentId = "a1"),
            ),
        )
        val collapsed = todo(id = "a2", subtasks = listOf(subtask(id = "s4", parentId = "a2")))
        val state = todoState(active = listOf(expanded, collapsed), collapsedIds = setOf("a2"))

        // 카드는 미완료 자식만 나열하고(s2 제외), 접힌 카드는 아무것도 그리지 않는다(s4 제외).
        assertThat(state.subtaskVisibleCount).isEqualTo(2)
    }

    @Test
    fun subtaskVisibleCount_ignoresCompletedCards() {
        // 완료 카드는 체크 전용이라 하위를 그리지 않는다 — 세면 화면에 없는 행을 노출로 집계한다.
        val done = todo(id = "d1", subtasks = listOf(subtask(id = "s1", parentId = "d1")))
        val state = todoState(done = listOf(done))

        assertThat(state.subtaskVisibleCount).isEqualTo(0)
    }
}
