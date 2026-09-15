package com.untangle.feature.todo.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.untangle.feature.todo.domain.model.SubtaskDraft
import com.untangle.feature.todo.domain.model.TaskStatus
import com.untangle.feature.todo.domain.repository.TodoRepository
import com.untangle.feature.todo.presentation.contract.state.toEditDraft
import com.untangle.feature.todo.subtask
import com.untangle.feature.todo.todo
import io.mockk.Called
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.time.Instant

/** 연 시점의 초안과의 diff만 쓴다 — 되쓰기는 손대지 않은 필드의 스탬프를 흔들고 남의 쓰기를 되돌린다. */
class SaveTodoEditUseCaseTest {

    private val repository = mockk<TodoRepository>(relaxUnitFun = true)

    private val useCase = SaveTodoEditUseCase(repository = repository)

    private val withReminder = todo(id = "t1").toEditDraft().copy(remindAt = Instant.parse("2026-09-09T19:00:00Z"))

    @Test
    fun invoke_changedFields_areWrittenOnce() = runTest {
        val initial = todo(id = "t1", title = "옛 제목").toEditDraft()

        useCase(
            initial = initial,
            draft = initial.copy(title = "새 제목", memo = "  메모  ", estimatedMinutes = 30),
        )

        coVerify(exactly = 1) {
            repository.updateDetails(id = "t1", title = "새 제목", memo = "메모", estimatedMinutes = 30)
        }
    }

    @Test
    fun invoke_blankTitle_keepsTheLastSavedName_withoutLosingSiblingFields() = runTest {
        val initial = todo(id = "t1", title = "원래 제목").toEditDraft()

        useCase(initial = initial, draft = initial.copy(title = "   ", memo = "메모"))

        coVerify(exactly = 1) {
            repository.updateDetails(id = "t1", title = "원래 제목", memo = "메모", estimatedMinutes = null)
        }
    }

    @Test
    fun invoke_blankMemo_isPersistedAsNull() = runTest {
        val initial = todo(id = "t1", memo = "옛 메모").toEditDraft()

        useCase(initial = initial, draft = initial.copy(memo = "   "))

        coVerify(exactly = 1) {
            repository.updateDetails(id = "t1", title = initial.title, memo = null, estimatedMinutes = initial.estimatedMinutes)
        }
    }

    @Test
    fun invoke_newSubtaskRow_isInsertedUnderTheParent() = runTest {
        coEvery { repository.add(any(), any(), any(), any()) } returns "s-new"
        val initial = todo(id = "t1").toEditDraft()

        useCase(
            initial = initial,
            draft = initial.copy(
                subtasks = listOf(
                    SubtaskDraft(localKey = "k1", remoteId = null, title = "  1단계  ", isDone = false),
                ),
            ),
        )

        coVerify(exactly = 1) {
            repository.add(title = "1단계", estimatedMinutes = null, parentId = "t1", memo = null)
        }
        coVerify(exactly = 0) { repository.setStatus(any(), any()) }
    }

    @Test
    fun invoke_newSubtaskCheckedInTheSheet_isInsertedThenToggled() = runTest {
        // 저장 전 행에는 id가 없어 완료 상태를 insert에 실을 수 없다 — 발급된 id로 이어서 토글한다.
        coEvery { repository.add(any(), any(), any(), any()) } returns "s-new"
        val initial = todo(id = "t1").toEditDraft()

        useCase(
            initial = initial,
            draft = initial.copy(
                subtasks = listOf(
                    SubtaskDraft(localKey = "k1", remoteId = null, title = "1단계", isDone = true),
                ),
            ),
        )

        coVerifyOrder {
            repository.add(title = "1단계", estimatedMinutes = null, parentId = "t1", memo = null)
            repository.setStatus("s-new", TaskStatus.DONE)
        }
    }

    @Test
    fun invoke_emptyNewSubtaskRow_isNotCommitted() = runTest {
        val initial = todo(id = "t1").toEditDraft()

        useCase(
            initial = initial,
            draft = initial.copy(
                subtasks = listOf(
                    SubtaskDraft(localKey = "k1", remoteId = null, title = "   ", isDone = false),
                ),
            ),
        )

        coVerify(exactly = 0) { repository.add(any(), any(), any(), any()) }
    }

    @Test
    fun invoke_rowDroppedFromTheDraft_isDeleted() = runTest {
        val origin = todo(
            id = "t1",
            subtasks = listOf(
                subtask(id = "s1", parentId = "t1"),
                subtask(id = "s2", parentId = "t1"),
            ),
        )
        val draft = origin.toEditDraft()

        useCase(
            initial = draft,
            draft = draft.copy(subtasks = draft.subtasks.filter { it.remoteId == "s1" }),
        )

        coVerify(exactly = 1) { repository.delete("s2") }
        coVerify(exactly = 0) { repository.delete("s1") }
    }

    @Test
    fun invoke_renamedSubtask_goesThroughTheNarrowTitleSeam() = runTest {
        val origin = todo(id = "t1", subtasks = listOf(subtask(id = "s1", parentId = "t1", title = "1단계")))
        val draft = origin.toEditDraft()

        useCase(
            initial = draft,
            draft = draft.copy(subtasks = draft.subtasks.map { it.copy(title = "  고친 단계  ") }),
        )

        coVerify(exactly = 1) { repository.updateTitle("s1", "고친 단계") }
        coVerify(exactly = 0) { repository.updateDetails(any(), any(), any(), any()) }
    }

    @Test
    fun invoke_blankedSubtaskTitle_keepsTheStoredName() = runTest {
        val origin = todo(id = "t1", subtasks = listOf(subtask(id = "s1", parentId = "t1", title = "1단계")))
        val draft = origin.toEditDraft()

        useCase(
            initial = draft,
            draft = draft.copy(subtasks = draft.subtasks.map { it.copy(title = "  ") }),
        )

        coVerify(exactly = 0) { repository.updateTitle(any(), any()) }
    }

    @Test
    fun invoke_flippedCheckboxes_toggleTheParentAndTheRow() = runTest {
        val origin = todo(
            id = "t1",
            status = TaskStatus.ACTIVE,
            subtasks = listOf(subtask(id = "s1", parentId = "t1", isDone = true)),
        )
        val draft = origin.toEditDraft()

        useCase(
            initial = draft,
            draft = draft.copy(isDone = true, subtasks = draft.subtasks.map { it.copy(isDone = false) }),
        )

        coVerify(exactly = 1) { repository.setStatus("t1", TaskStatus.DONE) }
        coVerify(exactly = 1) { repository.setStatus("s1", TaskStatus.ACTIVE) }
    }

    @Test
    fun invoke_unchangedDraft_writesNothing() = runTest {
        val origin = todo(
            id = "t1",
            title = "제목",
            memo = "메모",
            estimatedMinutes = 15,
            subtasks = listOf(
                subtask(id = "s1", parentId = "t1", title = "1단계"),
                subtask(id = "s2", parentId = "t1", title = "2단계", isDone = true),
            ),
        )

        val initial = origin.toEditDraft()

        useCase(initial = initial, draft = initial)

        verify { repository wasNot Called }
    }

    @Test
    fun invoke_unchangedDraftWithoutMemo_writesNothing() = runTest {
        val initial = todo(id = "t1", memo = null).toEditDraft()

        useCase(initial = initial, draft = initial)

        verify { repository wasNot Called }
    }

    @Test
    fun invoke_unchangedReminder_isNotRewritten() = runTest {
        val rejected = useCase(initial = withReminder, draft = withReminder.copy(title = "고친 제목"))

        assertThat(rejected).isFalse()
        coVerify(exactly = 0) { repository.setRemindAt(any(), any()) }
    }

    @Test
    fun invoke_clearedReminder_writesNull() = runTest {
        coEvery { repository.setRemindAt("t1", null) } returns true

        val rejected = useCase(initial = withReminder, draft = withReminder.copy(remindAt = null))

        assertThat(rejected).isFalse()
        coVerify(exactly = 1) { repository.setRemindAt("t1", null) }
    }

    @Test
    fun invoke_pastReminder_isRejected_andLeavesTheStoredTimeAlone() = runTest {
        coEvery { repository.setRemindAt("t1", Instant.parse("2026-09-09T09:00:00Z")) } returns false

        val rejected = useCase(initial = withReminder, draft = withReminder.copy(remindAt = Instant.parse("2026-09-09T09:00:00Z")))

        assertThat(rejected).isTrue()
        coVerify(exactly = 1) { repository.setRemindAt("t1", Instant.parse("2026-09-09T09:00:00Z")) }
    }
}
