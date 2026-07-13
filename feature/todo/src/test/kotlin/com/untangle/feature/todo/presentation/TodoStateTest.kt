package com.untangle.feature.todo.presentation

import com.google.common.truth.Truth.assertThat
import com.untangle.core.common.model.Importance
import com.untangle.feature.todo.todo
import com.untangle.feature.todo.todoState
import org.junit.Test

/**
 * Pure derived getters on [TodoContract.State] (no ViewModel, no mocks — just a State instance):
 * the importance section buckets [now]/[next]/[later], the [isEmpty] flag, and [editTarget]
 * resolution across the active/done sections. `reduce` (the ViewModel's `protected` state machine)
 * is intentionally out of scope — these getters cover the derivations without a Hilt/ViewModel host.
 */
class TodoStateTest {

    // ---- now / next / later importance buckets ----

    @Test
    fun sections_bucketActiveByImportance() {
        val high = todo(id = "h", importance = Importance.HIGH)
        val medium = todo(id = "m", importance = Importance.MEDIUM)
        val low = todo(id = "l", importance = Importance.LOW)
        val state = todoState(active = listOf(high, medium, low))

        assertThat(state.now).containsExactly(high)
        assertThat(state.next).containsExactly(medium)
        assertThat(state.later).containsExactly(low)
    }

    @Test
    fun sections_preserveActiveOrderWithinBucket() {
        val first = todo(id = "h1", importance = Importance.HIGH)
        val second = todo(id = "h2", importance = Importance.HIGH)
        val state = todoState(active = listOf(first, second))

        assertThat(state.now).containsExactly(first, second).inOrder()
        assertThat(state.next).isEmpty()
        assertThat(state.later).isEmpty()
    }

    @Test
    fun sections_emptyActive_allBucketsEmpty() {
        val state = todoState(active = emptyList())
        assertThat(state.now).isEmpty()
        assertThat(state.next).isEmpty()
        assertThat(state.later).isEmpty()
    }

    // ---- isEmpty ----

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

    // ---- editTarget ----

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
        // Same id in both sections (an edit-sheet check can move it 할 일↔완료) — active wins.
        val activeCopy = todo(id = "x", title = "active-copy")
        val doneCopy = todo(id = "x", title = "done-copy")
        val state = todoState(active = listOf(activeCopy), done = listOf(doneCopy), editTargetId = "x")
        assertThat(state.editTarget).isEqualTo(activeCopy)
        assertThat(state.editTarget?.title).isEqualTo("active-copy")
    }

    @Test
    fun editTarget_nullWhenTargetVanished() {
        // The sheet dismisses itself when the target is archived/deleted out of both sections.
        val state = todoState(active = listOf(todo(id = "a1")), done = listOf(todo(id = "d1")), editTargetId = "gone")
        assertThat(state.editTarget).isNull()
    }
}
