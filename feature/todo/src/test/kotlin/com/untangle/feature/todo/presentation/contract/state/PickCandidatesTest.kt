package com.untangle.feature.todo.presentation.contract.state

import com.google.common.truth.Truth.assertThat
import com.untangle.feature.todo.domain.model.TaskStatus
import com.untangle.feature.todo.domain.model.Todo
import com.untangle.feature.todo.subtask
import com.untangle.feature.todo.todo
import org.junit.Test
import java.time.Instant

class PickCandidatesTest {

    @Test
    fun `후보에 완료·보관 부모가 없고 순서는 행동 큐와 같다`() {
        val early = Instant.parse("2026-09-23T01:00:00Z")
        val candidates = success(
            todo(id = "d1", status = TaskStatus.DONE, completedAt = Instant.parse("2026-09-23T05:00:00Z")),
            todo(id = "a1", status = TaskStatus.ARCHIVED),
            split("p1", pending = listOf("s1", "s2")),
            todo(id = "p2"),
            // 알림 시각이 이른 부모는 삽입 순서와 무관하게 앞에 온다 — 큐의 순서 그대로다.
            todo(id = "p0", remindAt = early),
        ).pickCandidates(nowActionId = "s1")

        assertThat(candidates.map { it.parentId }).containsExactly("p0", "p1", "p2").inOrder()
    }

    @Test
    fun `지금 행동이 속한 세트를 펼치면 지금을 뺀 첫 미완료 하위가 고를 행동이다`() {
        val set = success(split("p1", done = listOf("s0"), pending = listOf("s1", "s2", "s3")))
            .pickCandidates(nowActionId = "s1")
            .single() as PickCandidateUiState.Set

        // 첫 행에만 '다음에 올라올 것'이 붙고 그것이 '다음으로'가 쓰는 id 다.
        assertThat(set.pending.map { it.id }).containsExactly("s2", "s3").inOrder()
        assertThat(set.actionId).isEqualTo("s2")
        assertThat(set.completedCount).isEqualTo(1)
        assertThat(set.totalCount).isEqualTo(4)
    }

    @Test
    fun `지금을 빼면 미완료가 없는 세트는 후보에서 빠진다`() {
        val candidates = success(split("p1", pending = listOf("s1")), todo(id = "p2"))
            .pickCandidates(nowActionId = "s1")

        // 올리면 눌러도 아무 일도 없는 행이 생긴다.
        assertThat(candidates.map { it.parentId }).containsExactly("p2")
    }

    @Test
    fun `지금 행동이 부모 자신인 단독 행은 후보에서 빠진다`() {
        val candidates = success(todo(id = "p1"), todo(id = "p2")).pickCandidates(nowActionId = "p1")

        assertThat(candidates.map { it.parentId }).containsExactly("p2")
    }

    @Test
    fun `하위 작업이 없는 부모는 단독 행이고 하위를 전부 완료한 부모는 그 수를 가진 단독 행이다`() {
        val candidates = success(
            todo(id = "p1"),
            split("p2", done = listOf("s1", "s2"), pending = emptyList()),
        ).pickCandidates(nowActionId = null)

        val bare = candidates[0] as PickCandidateUiState.Single
        val allDone = candidates[1] as PickCandidateUiState.Single
        assertThat(bare.subtaskCount).isEqualTo(0)
        assertThat(allDone.subtaskCount).isEqualTo(2)
        // 단독 행이 고르는 행동은 부모 자신이다.
        assertThat(allDone.actionId).isEqualTo("p2")
    }

    @Test
    fun `커밋 대기 중인 하위 작업은 세트의 행에서 빠지고 부모를 단독으로 올리지 않는다`() {
        val state = listOf(split("p1", pending = listOf("s1", "s2")))
            .toUiState(collapsedIds = emptySet(), completingIds = setOf("s2"))
            as TodoHomeUiState.Success

        // 남은 미완료가 지금뿐이라 고를 것이 없다.
        assertThat(state.pickCandidates(nowActionId = "s1")).isEmpty()
        // 마지막 미완료 하위가 커밋 대기이면 부모 자신은 큐에 남아 지금으로 올라오지만, 후보로는
        // 커밋이 끝나 단독이 될 때까지 오르지 않는다 — 고를 하위가 없는 세트를 올리지 않는다.
        val lastPending = listOf(split("p1", pending = listOf("s2")), todo(id = "p2"))
            .toUiState(collapsedIds = emptySet(), completingIds = setOf("s2"))
            as TodoHomeUiState.Success
        assertThat(lastPending.pickCandidates(nowActionId = "p2").map { it.parentId }).isEmpty()
        assertThat(lastPending.actionQueue().map { it.id }).containsExactly("p1", "p2").inOrder()
    }

    @Test
    fun `펼쳤던 세트가 후보에서 사라지면 펼침을 푼다`() {
        val sheet = PickSheetUiState(expandedSetId = "p1")
        val remaining = success(todo(id = "p2")).pickCandidates(nowActionId = null)

        assertThat(sheet.retainIn(remaining)).isEqualTo(PickSheetUiState())
        assertThat(sheet.retainIn(success(split("p1", pending = listOf("s1"))).pickCandidates(null)))
            .isEqualTo(sheet)
    }

    private fun success(vararg todos: Todo) =
        todos.toList().toUiState(collapsedIds = emptySet(), completingIds = emptySet())
            as TodoHomeUiState.Success

    private fun split(id: String, done: List<String> = emptyList(), pending: List<String>) = todo(
        id = id,
        title = "$id 제목",
        subtasks = done.map { subtask(id = it, isDone = true, parentId = id) } +
            pending.map { subtask(id = it, isDone = false, parentId = id) },
    )
}
