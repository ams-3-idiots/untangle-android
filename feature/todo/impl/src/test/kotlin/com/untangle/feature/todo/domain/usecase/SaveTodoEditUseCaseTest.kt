package com.untangle.feature.todo.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.untangle.feature.todo.domain.model.TaskStatus
import com.untangle.feature.todo.domain.repository.TodoRepository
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
import java.time.LocalDate
import java.time.LocalTime

/** 연 시점의 값과의 diff만 쓴다 — 되쓰기는 손대지 않은 필드의 스탬프를 흔들고 남의 쓰기를 되돌린다. */
class SaveTodoEditUseCaseTest {

    private val repository = mockk<TodoRepository>(relaxUnitFun = true).also {
        coEvery { it.setStatus(any(), any()) } returns false
        coEvery { it.delete(any()) } returns "2026-09-09T00:00:00.000Z"
    }

    private val useCase = SaveTodoEditUseCase(repository = repository)

    private val withReminder = todo(id = "t1", remindAt = Instant.parse("2026-09-09T19:00:00Z"))

    @Test
    fun invoke_changedFields_areWrittenOnce() = runTest {
        val initial = todo(id = "t1", title = "옛 제목")

        val result = useCase(
            initial = initial,
            draft = initial.copy(title = "새 제목", memo = "  메모  ", estimatedMinutes = 30),
        )

        assertThat(result.title).isEqualTo("새 제목")
        assertThat(result.memo).isEqualTo("메모")
        assertThat(result.estimatedMinutes).isEqualTo(30)

        coVerify(exactly = 1) {
            repository.updateDetails(id = "t1", title = "새 제목", memo = "메모", estimatedMinutes = 30)
        }
    }

    @Test
    fun invoke_blankTitle_keepsTheLastSavedName_withoutLosingSiblingFields() = runTest {
        val initial = todo(id = "t1", title = "원래 제목")

        val result = useCase(initial = initial, draft = initial.copy(title = "   ", memo = "메모"))

        assertThat(result.title).isEqualTo("원래 제목")

        coVerify(exactly = 1) {
            repository.updateDetails(id = "t1", title = "원래 제목", memo = "메모", estimatedMinutes = null)
        }
    }

    @Test
    fun invoke_blankMemo_isPersistedAsNull() = runTest {
        val initial = todo(id = "t1", memo = "옛 메모")

        useCase(initial = initial, draft = initial.copy(memo = "   "))

        coVerify(exactly = 1) {
            repository.updateDetails(id = "t1", title = initial.title, memo = null, estimatedMinutes = initial.estimatedMinutes)
        }
    }

    @Test
    fun invoke_reorderedSubtasks_areWrittenInTheDraftOrder() = runTest {
        coEvery { repository.add(any(), any(), any(), any()) } returns "s-new"
        val a = subtask(id = "a", parentId = "t1")
        val b = subtask(id = "b", parentId = "t1")
        val initial = todo(id = "t1", subtasks = listOf(a, b))

        useCase(initial = initial, draft = initial.copy(subtasks = listOf(subtask(id = "draft-1", parentId = "t1"), b, a)))

        coVerify(exactly = 1) { repository.reorder(listOf("s-new", "b", "a")) }
    }

    @Test
    fun invoke_newSubtaskLeftAtTheEnd_doesNotReorder() = runTest {
        coEvery { repository.add(any(), any(), any(), any()) } returns "s-new"
        val a = subtask(id = "a", parentId = "t1")
        val initial = todo(id = "t1", subtasks = listOf(a))

        useCase(initial = initial, draft = initial.copy(subtasks = listOf(a, subtask(id = "draft-1", parentId = "t1"))))

        coVerify(exactly = 0) { repository.reorder(any()) }
    }

    @Test
    fun invoke_newSubtaskRow_isInsertedUnderTheParent() = runTest {
        coEvery { repository.add(any(), any(), any(), any()) } returns "s-new"
        val initial = todo(id = "t1")

        val result = useCase(
            initial = initial,
            draft = initial.copy(
                subtasks = listOf(
                    subtask(id = "draft-1", parentId = "t1", title = "  1단계  "),
                ),
            ),
        )

        assertThat(result.subtasks).containsExactly(
            subtask(id = "s-new", parentId = "t1", title = "1단계"),
        )

        coVerify(exactly = 1) {
            repository.add(title = "1단계", estimatedMinutes = null, parentId = "t1", memo = null)
        }
        coVerify(exactly = 0) { repository.setStatus(any(), any()) }
    }

    @Test
    fun invoke_newSubtaskCheckedInTheSheet_isInsertedThenToggled() = runTest {
        // 초안 행의 id는 임시 목록 키라 저장된 행을 가리키지 않는다 — 발급된 id로 이어서 토글한다.
        coEvery { repository.add(any(), any(), any(), any()) } returns "s-new"
        val initial = todo(id = "t1")

        val result = useCase(
            initial = initial,
            draft = initial.copy(
                subtasks = listOf(
                    subtask(id = "draft-1", parentId = "t1", title = "1단계", isDone = true),
                ),
            ),
        )

        assertThat(result.subtasks).containsExactly(
            subtask(id = "s-new", parentId = "t1", title = "1단계", isDone = true),
        )

        coVerifyOrder {
            repository.add(title = "1단계", estimatedMinutes = null, parentId = "t1", memo = null)
            repository.setStatus("s-new", TaskStatus.DONE)
        }
        coVerify(exactly = 0) { repository.setStatus("draft-1", any()) }
    }

    @Test
    fun invoke_emptyNewSubtaskRow_isNotCommitted() = runTest {
        val initial = todo(id = "t1")

        val result = useCase(
            initial = initial,
            draft = initial.copy(
                subtasks = listOf(
                    subtask(id = "draft-1", parentId = "t1", title = "   "),
                ),
            ),
        )

        assertThat(result).isEqualTo(initial)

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

        useCase(
            initial = origin,
            draft = origin.copy(subtasks = origin.subtasks.filter { it.id == "s1" }),
        )

        coVerify(exactly = 1) { repository.delete("s2") }
        coVerify(exactly = 0) { repository.delete("s1") }
    }

    @Test
    fun invoke_renamedSubtask_goesThroughTheNarrowTitleSeam() = runTest {
        val origin = todo(id = "t1", subtasks = listOf(subtask(id = "s1", parentId = "t1", title = "1단계")))

        useCase(
            initial = origin,
            draft = origin.copy(subtasks = origin.subtasks.map { it.copy(title = "  고친 단계  ") }),
        )

        coVerify(exactly = 1) { repository.updateTitle("s1", "고친 단계") }
        coVerify(exactly = 0) { repository.updateDetails(any(), any(), any(), any()) }
    }

    @Test
    fun invoke_blankedSubtaskTitle_keepsTheStoredName() = runTest {
        val origin = todo(id = "t1", subtasks = listOf(subtask(id = "s1", parentId = "t1", title = "1단계")))

        useCase(
            initial = origin,
            draft = origin.copy(subtasks = origin.subtasks.map { it.copy(title = "  ") }),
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

        useCase(
            initial = origin,
            draft = origin.copy(
                status = TaskStatus.DONE,
                subtasks = origin.subtasks.map { it.copy(isDone = false) },
            ),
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

        val result = useCase(initial = origin, draft = origin)

        assertThat(result).isEqualTo(origin)
        verify { repository wasNot Called }
    }

    @Test
    fun invoke_unchangedDraftWithoutMemo_writesNothing() = runTest {
        val initial = todo(id = "t1", memo = null)

        useCase(initial = initial, draft = initial)

        verify { repository wasNot Called }
    }

    @Test
    fun invoke_statusOnlyEdit_preservesTheMemoThatWasNotWritten() = runTest {
        val initial = todo(id = "t1", memo = "  메모  ")

        val result = useCase(initial = initial, draft = initial.copy(status = TaskStatus.DONE))

        assertThat(result.memo).isEqualTo("  메모  ")
        assertThat(result.status).isEqualTo(TaskStatus.DONE)
        coVerify(exactly = 0) { repository.updateDetails(any(), any(), any(), any()) }
        coVerify(exactly = 1) { repository.setStatus("t1", TaskStatus.DONE) }
    }

    @Test
    fun invoke_unchangedMemoWithWhitespace_doesNotNormalizeOnlyTheResult() = runTest {
        val initial = todo(id = "t1", memo = "  메모  ")

        val result = useCase(initial = initial, draft = initial)

        assertThat(result).isEqualTo(initial)
        verify { repository wasNot Called }
    }

    @Test
    fun invoke_unchangedSchedule_isNotRewritten() = runTest {
        val result = useCase(initial = withReminder, draft = withReminder.copy(title = "고친 제목"))

        assertThat(result.remindAt).isEqualTo(withReminder.remindAt)
        coVerify(exactly = 0) { repository.setSchedules(any(), any(), any()) }
    }

    @Test
    fun invoke_clearedReminder_writesNullWithTheSameSchedule() = runTest {
        coEvery { repository.setSchedules(any(), any(), any()) } returns emptySet()

        val result = useCase(initial = withReminder, draft = withReminder.copy(remindAt = null))

        assertThat(result.remindAt).isNull()
        coVerify(exactly = 1) { repository.setSchedules(null, null, mapOf("t1" to null)) }
    }

    @Test
    fun invoke_newSchedule_writesDayStartAndReminderTogether() = runTest {
        coEvery { repository.setSchedules(any(), any(), any()) } returns emptySet()
        val initial = todo(id = "t1")
        val draft = initial.copy(plannedFor = DAY, startTime = START, remindAt = REMIND)

        val result = useCase(initial = initial, draft = draft)

        assertThat(result.plannedFor).isEqualTo(DAY)
        assertThat(result.startTime).isEqualTo(START)
        assertThat(result.remindAt).isEqualTo(REMIND)
        coVerify(exactly = 1) { repository.setSchedules(DAY, START, mapOf("t1" to REMIND)) }
    }

    @Test
    fun invoke_rejectedReminder_keepsTheScheduleWithoutTheReminder() = runTest {
        coEvery { repository.setSchedules(any(), any(), any()) } returns setOf("t1")
        val initial = todo(id = "t1")

        val result = useCase(
            initial = initial,
            draft = initial.copy(plannedFor = DAY, startTime = START, remindAt = REMIND),
        )

        assertThat(result.plannedFor).isEqualTo(DAY)
        assertThat(result.remindAt).isNull()
    }

    private companion object {
        val DAY: LocalDate = LocalDate.of(2026, 9, 10)
        val START: LocalTime = LocalTime.of(14, 0)
        val REMIND: Instant = Instant.parse("2026-09-10T04:50:00Z")
    }
}
