package com.untangle.feature.todo.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.untangle.feature.todo.domain.model.todo.SubtaskDraft
import com.untangle.feature.todo.domain.model.todo.TaskStatus
import com.untangle.feature.todo.domain.model.todo.toEditDraft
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
import java.time.Clock
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/** 스냅샷과 초안의 diff만 쓴다 — 되쓰기는 손대지 않은 필드의 스탬프를 흔들고 남의 쓰기를 되돌린다. */
class SaveTodoEditUseCaseTest {

    private val repository = mockk<TodoRepository>(relaxUnitFun = true)

    /** 시계를 고정해야 "지난 시각"이 달력이 아니라 이 값 기준으로 결정된다. */
    private val now = LocalDateTime.of(2026, 9, 9, 10, 0).atZone(ZoneId.systemDefault()).toInstant()
    private val clock = Clock.fixed(now, ZoneId.systemDefault())

    private val useCase = SaveTodoEditUseCase(
        repository = repository,
        toggleTodo = ToggleTodoUseCase(repository),
        setReminder = SetTodoReminderUseCase(repository, clock),
    )

    private fun instantAt(time: LocalTime) =
        LocalDateTime.of(2026, 9, 9, time.hour, time.minute).atZone(ZoneId.systemDefault()).toInstant()

    @Test
    fun invoke_changedFields_areWrittenOnce() = runTest {
        val origin = todo(id = "t1", title = "옛 제목")

        useCase(
            origin = origin,
            draft = origin.toEditDraft().copy(title = "새 제목", memo = "  메모  ", estimatedMinutes = 30),
        )

        coVerify(exactly = 1) {
            repository.updateDetails(id = "t1", title = "새 제목", memo = "메모", estimatedMinutes = 30)
        }
    }

    @Test
    fun invoke_blankTitle_keepsTheLastSavedName_withoutLosingSiblingFields() = runTest {
        val origin = todo(id = "t1", title = "원래 제목")

        useCase(origin = origin, draft = origin.toEditDraft().copy(title = "   ", memo = "메모"))

        coVerify(exactly = 1) {
            repository.updateDetails(id = "t1", title = "원래 제목", memo = "메모", estimatedMinutes = null)
        }
    }

    @Test
    fun invoke_blankMemo_isPersistedAsNull() = runTest {
        val origin = todo(id = "t1", memo = "옛 메모")

        useCase(origin = origin, draft = origin.toEditDraft().copy(memo = "   "))

        coVerify(exactly = 1) {
            repository.updateDetails(id = "t1", title = origin.title, memo = null, estimatedMinutes = origin.estimatedMinutes)
        }
    }

    @Test
    fun invoke_newSubtaskRow_isInsertedUnderTheParent() = runTest {
        coEvery { repository.add(any(), any(), any(), any()) } returns "s-new"
        val origin = todo(id = "t1")

        useCase(
            origin = origin,
            draft = origin.toEditDraft().copy(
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
        val origin = todo(id = "t1")

        useCase(
            origin = origin,
            draft = origin.toEditDraft().copy(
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
        val origin = todo(id = "t1")

        useCase(
            origin = origin,
            draft = origin.toEditDraft().copy(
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
            origin = origin,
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
            origin = origin,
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
            origin = origin,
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
            origin = origin,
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

        useCase(origin = origin, draft = origin.toEditDraft())

        verify { repository wasNot Called }
    }

    @Test
    fun invoke_unchangedReminder_isNotRewritten() = runTest {
        val origin = todo(id = "t1", remindAt = instantAt(LocalTime.of(19, 0)))

        val rejected = useCase(origin = origin, draft = origin.toEditDraft())

        assertThat(rejected).isFalse()
        coVerify(exactly = 0) { repository.setRemindAt(any(), any()) }
    }

    @Test
    fun invoke_clearedReminder_writesNull() = runTest {
        val origin = todo(id = "t1", remindAt = instantAt(LocalTime.of(19, 0)))

        val rejected = useCase(origin = origin, draft = origin.toEditDraft().copy(remindAt = null))

        assertThat(rejected).isFalse()
        coVerify(exactly = 1) { repository.setRemindAt("t1", null) }
    }

    @Test
    fun invoke_pastReminder_isRejected_andLeavesTheStoredTimeAlone() = runTest {
        val origin = todo(id = "t1", remindAt = instantAt(LocalTime.of(19, 0)))

        val rejected = useCase(origin = origin, draft = origin.toEditDraft().copy(remindAt = LocalTime.of(9, 0)))

        assertThat(rejected).isTrue()
        coVerify(exactly = 0) { repository.setRemindAt(any(), any()) }
    }
}
