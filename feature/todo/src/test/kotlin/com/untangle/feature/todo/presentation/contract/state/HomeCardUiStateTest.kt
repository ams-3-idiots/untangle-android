package com.untangle.feature.todo.presentation.contract.state

import com.google.common.truth.Truth.assertThat
import com.untangle.feature.todo.domain.model.HomeCardState
import com.untangle.feature.todo.domain.model.HomeViewMode
import com.untangle.feature.todo.domain.model.NextOrigin
import com.untangle.feature.todo.domain.model.TaskStatus
import com.untangle.feature.todo.domain.model.Todo
import com.untangle.feature.todo.subtask
import com.untangle.feature.todo.todo
import org.junit.Test
import java.time.Instant

class HomeCardUiStateTest {

    @Test
    fun `하위 작업이 있는 부모에서 첫 미완료 하위가 지금이고 둘째가 다음이다`() {
        val card = success(split("p1", done = listOf("s0"), pending = listOf("s1", "s2")))
            .toCardUiState(HomeCardState.Derived)

        assertThat(card.now?.id).isEqualTo("s1")
        assertThat(card.next?.id).isEqualTo("s2")
        // 목표 줄은 부모 제목이고, 카드가 그것을 작게 그린다.
        assertThat(card.now?.goal).isEqualTo("p1 제목")
        assertThat(card.now?.todoId).isEqualTo("p1")
    }

    @Test
    fun `하위 작업이 없는 부모는 부모 자신이 행동이고 목표 줄이 비어 있다`() {
        val card = success(todo(id = "p1", title = "장 보기")).toCardUiState(HomeCardState.Derived)

        assertThat(card.now?.id).isEqualTo("p1")
        assertThat(card.now?.title).isEqualTo("장 보기")
        assertThat(card.now?.goal).isNull()
        assertThat(card.now?.todoId).isEqualTo("p1")
    }

    @Test
    fun `하위 작업을 전부 완료한 부모가 마지막 행동으로 오른다`() {
        val card = success(split("p1", done = listOf("s1", "s2"), pending = emptyList()))
            .toCardUiState(HomeCardState.Derived)

        // 마지막 하위를 완료해도 부모를 자동 완료하지 않으므로 부모가 한 번 더 올라온다.
        assertThat(card.now?.id).isEqualTo("p1")
        assertThat(card.now?.goal).isNull()
    }

    @Test
    fun `마지막 미완료 하위가 지금이면 다른 부모가 아니라 부모 자신이 다음이다`() {
        val card = success(split("p1", done = listOf("s1"), pending = listOf("s2")), todo(id = "p2"))
            .toCardUiState(HomeCardState.Derived)

        assertThat(card.now?.id).isEqualTo("s2")
        assertThat(card.next?.id).isEqualTo("p1")
        assertThat(card.next?.goal).isNull()
    }

    @Test
    fun `다음은 지금의 부모를 먼저 소진하고 그다음에야 다른 부모로 간다`() {
        val todos = arrayOf(
            split("p1", done = emptyList(), pending = listOf("s1", "s2")),
            split("p2", done = emptyList(), pending = listOf("t1", "t2")),
        )

        // 고른 다음(t1)이 지금이 된 뒤 — 목록상 앞선 p1 의 s1 이 아니라 p2 의 t2 가 다음이다.
        val inP2 = success(*todos).toCardUiState(HomeCardState.Derived.copy(nowActionId = "t1"))
        assertThat(inP2.now?.id).isEqualTo("t1")
        assertThat(inP2.next?.id).isEqualTo("t2")

        // p2 의 하위를 다 끝내 p2 자신이 지금이면 p2 에 남은 행동이 없어 목록 순서의 다른 부모(p1)로 간다.
        val p2Done = success(
            split("p1", done = emptyList(), pending = listOf("s1", "s2")),
            split("p2", done = listOf("t1", "t2"), pending = emptyList()),
        ).toCardUiState(HomeCardState.Derived.copy(nowActionId = "p2"))
        assertThat(p2Done.now?.id).isEqualTo("p2")
        assertThat(p2Done.next?.id).isEqualTo("s1")
    }

    @Test
    fun `카드의 알림 시각은 언제나 부모의 값이다`() {
        val at = Instant.parse("2026-09-22T05:00:00.000Z")
        val parent = todo(
            id = "p1",
            title = "p1 제목",
            remindAt = at,
            subtasks = listOf(subtask(id = "s1", parentId = "p1")),
        )

        val card = success(parent).toCardUiState(HomeCardState.Derived)

        // 하위 작업 행에는 알림 시각이 없다 — 비우면 카드의 그 줄이 영영 비어 있다.
        assertThat(card.now?.remindAt).isEqualTo(at)
    }

    @Test
    fun `저장된 지금 id가 큐에 없으면 그 값만 버리고 큐의 첫 행동을 쓴다`() {
        val stored = HomeCardState.Derived.copy(nowActionId = "사라진-행동")

        val card = success(todo(id = "p1"), todo(id = "p2")).toCardUiState(stored)

        assertThat(card.now?.id).isEqualTo("p1")
        assertThat(card.next?.id).isEqualTo("p2")
    }

    @Test
    fun `저장된 지금과 다음이 큐에 있으면 파생을 덮는다`() {
        val stored = HomeCardState.Derived.copy(
            nowActionId = "p3",
            nextActionId = "p1",
            nextOrigin = NextOrigin.SENT_BACK,
        )

        val card = success(todo(id = "p1"), todo(id = "p2"), todo(id = "p3")).toCardUiState(stored)

        assertThat(card.now?.id).isEqualTo("p3")
        assertThat(card.next?.id).isEqualTo("p1")
        assertThat(card.isNextSentBack).isTrue()
    }

    @Test
    fun `다음이 파생 값이면 뒤로 보냄 라벨을 쓰지 않는다`() {
        // 출처는 다음 id 가 저장된 값일 때만 뜻이 있다.
        val stored = HomeCardState.Derived.copy(
            nextActionId = "사라진-행동",
            nextOrigin = NextOrigin.SENT_BACK,
        )

        val card = success(todo(id = "p1"), todo(id = "p2")).toCardUiState(stored)

        assertThat(card.next?.id).isEqualTo("p2")
        assertThat(card.isNextSentBack).isFalse()
    }

    @Test
    fun `행동이 하나뿐이면 다음이 없다`() {
        val card = success(todo(id = "p1")).toCardUiState(HomeCardState.Derived)

        assertThat(card.now?.id).isEqualTo("p1")
        assertThat(card.next).isNull()
    }

    @Test
    fun `완료가 커밋되기를 기다리는 행동은 큐에서 빠진다`() {
        val state = listOf(todo(id = "p1"), todo(id = "p2"))
            .toUiState(collapsedIds = emptySet(), completingIds = setOf("p1"))
            as TodoHomeUiState.Success

        val card = state.toCardUiState(HomeCardState.Derived)

        // 남겨 두면 방금 체크한 것이 지금 카드로 되돌아온다.
        assertThat(card.now?.id).isEqualTo("p2")
        assertThat(card.next).isNull()
    }

    @Test
    fun `완료한 부모는 큐에 오르지 않는다`() {
        val card = success(
            todo(id = "d1", status = TaskStatus.DONE, completedAt = Instant.parse("2026-09-22T05:00:00.000Z")),
            todo(id = "p1"),
        ).toCardUiState(HomeCardState.Derived)

        assertThat(card.now?.id).isEqualTo("p1")
        assertThat(card.next).isNull()
    }

    @Test
    fun `큐가 비면 지금도 다음도 없다`() {
        val card = success(
            todo(id = "d1", status = TaskStatus.DONE, completedAt = Instant.parse("2026-09-22T05:00:00.000Z")),
        ).toCardUiState(HomeCardState.Derived)

        assertThat(card.now).isNull()
        assertThat(card.next).isNull()
        assertThat(HomeCardState.Derived.viewMode).isEqualTo(HomeViewMode.CARD)
    }

    private fun success(vararg todos: Todo) =
        todos.toList().toUiState(collapsedIds = emptySet(), completingIds = emptySet())
            as TodoHomeUiState.Success

    /** 하위 작업은 완료분이 앞에 와도 미완료만 순서대로 큐에 오른다. */
    private fun split(id: String, done: List<String>, pending: List<String>) = todo(
        id = id,
        title = "$id 제목",
        subtasks = done.map { subtask(id = it, isDone = true, parentId = id) } +
            pending.map { subtask(id = it, isDone = false, parentId = id) },
    )
}
