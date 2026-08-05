package com.untangle.feature.todo.presentation

import com.google.common.truth.Truth.assertThat
import com.untangle.core.common.model.Importance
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
        // DAO가 중요도 high→low로 주므로 flat 리스트가 다시 정렬해서는 안 된다.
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
    fun isAtDailyCap_falseBelowTheCap() {
        val state = todoState(active = listOf(todo(id = "a1"), todo(id = "a2")))
        assertThat(state.totalCount).isLessThan(MAX_TODAY_TODOS)
        assertThat(state.isAtDailyCap).isFalse()
    }

    @Test
    fun isAtDailyCap_trueAtTheCap() {
        val state = todoState(active = listOf(todo(id = "a1"), todo(id = "a2"), todo(id = "a3")))
        assertThat(state.isAtDailyCap).isTrue()
    }

    @Test
    fun isAtDailyCap_countsCompletedTasksToo() {
        // 완료해도 "오늘 몫"을 이미 쓴 것 — 체크했다고 자리가 다시 열리지는 않는다.
        val state = todoState(active = listOf(todo(id = "a1")), done = listOf(todo(id = "d1"), todo(id = "d2")))
        assertThat(state.isAtDailyCap).isTrue()
    }

    @Test
    fun isAtDailyCap_trueAboveTheCap() {
        // 상한 밖에서 들어온 항목(보관 되돌리기 등)이 있어도 감춤 판정은 유지된다.
        val state = todoState(
            active = listOf(todo(id = "a1"), todo(id = "a2"), todo(id = "a3"), todo(id = "a4")),
        )
        assertThat(state.isAtDailyCap).isTrue()
    }

    @Test
    fun isAtDailyCap_falseWhenEmpty() {
        assertThat(todoState().isAtDailyCap).isFalse()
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
    fun editTarget_nullWhenNoTargetId() {
        assertThat(todoState(active = listOf(todo(id = "a")), editTargetId = null).editTarget).isNull()
    }

    @Test
    fun editTarget_resolvesFromActiveSection() {
        val target = todo(id = "a2")
        val state = todoState(active = listOf(todo(id = "a1"), target), editTargetId = "a2")
        assertThat(state.editTarget).isEqualTo(target)
    }

    @Test
    fun editTarget_resolvesFromDoneSection() {
        val target = todo(id = "d1")
        val state = todoState(active = listOf(todo(id = "a1")), done = listOf(target), editTargetId = "d1")
        assertThat(state.editTarget).isEqualTo(target)
    }

    @Test
    fun editTarget_prefersActiveOverDoneOnIdCollision() {
        // 시트 안 체크가 할 일↔완료를 오갈 수 있어 두 섹션에 같은 id가 보일 수 있다 — active가 이긴다.
        val activeCopy = todo(id = "x", title = "active-copy")
        val doneCopy = todo(id = "x", title = "done-copy")
        val state = todoState(active = listOf(activeCopy), done = listOf(doneCopy), editTargetId = "x")
        assertThat(state.editTarget).isEqualTo(activeCopy)
        assertThat(state.editTarget?.title).isEqualTo("active-copy")
    }

    @Test
    fun editTarget_nullWhenTargetVanished() {
        val state = todoState(active = listOf(todo(id = "a1")), done = listOf(todo(id = "d1")), editTargetId = "gone")
        assertThat(state.editTarget).isNull()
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

        // 카드는 미완료 자식만 나열하고, 접힌 카드는 아무것도 그리지 않는다.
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
