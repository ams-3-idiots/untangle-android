package com.untangle.feature.plan.data.repository

import com.google.common.truth.Truth.assertThat
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.model.TaskEntity
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.confirmVerified
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Test

private val DAY = LocalDate.of(2026, 10, 5)
private const val NOW_ISO = "2026-10-05T03:00:00.000Z"

class PlanRepositoryImplTest {

    private val dao: TaskDao = mockk()
    private val clock = Clock.fixed(Instant.parse("2026-10-05T03:00:00Z"), ZoneId.of("Asia/Seoul"))
    private val repository = PlanRepositoryImpl(dao, clock)

    @Test
    fun `오늘은 시계가 가리키는 날짜다`() {
        assertThat(repository.today()).isEqualTo(DAY)
    }

    @Test
    fun `하루를 읽을 때 그 날짜 키로 조회만 하고 어떤 쓰기도 하지 않는다`() = runTest {
        every { dao.observePlanDay("2026-10-05") } returns flowOf(listOf(row("a", estimatedMinutes = null)))

        val tasks = repository.observeDay(DAY).first()

        assertThat(tasks.single().id).isEqualTo("a")
        assertThat(tasks.single().estimatedMinutes).isNull()
        verify(exactly = 1) { dao.observePlanDay("2026-10-05") }
        confirmVerified(dao)
    }

    @Test
    fun `체크는 active에서 done으로 바꾸고 완료 시각과 수정 시각에 같은 now를 쓴다`() = runTest {
        coEvery { dao.transitionStatusOfPlannedParent(any(), any(), any(), any(), any(), any()) } returns row("a")

        repository.setDone("a", DAY, isDone = true)

        coVerify(exactly = 1) {
            dao.transitionStatusOfPlannedParent(
                id = "a",
                day = "2026-10-05",
                from = "active",
                to = "done",
                completedAt = NOW_ISO,
                updatedAt = NOW_ISO,
            )
        }
        confirmVerified(dao)
    }

    @Test
    fun `되돌리기는 done에서 active로 바꾸고 완료 시각을 비운다`() = runTest {
        coEvery { dao.transitionStatusOfPlannedParent(any(), any(), any(), any(), any(), any()) } returns row("a", status = "done")

        repository.setDone("a", DAY, isDone = false)

        coVerify(exactly = 1) {
            dao.transitionStatusOfPlannedParent(
                id = "a",
                day = "2026-10-05",
                from = "done",
                to = "active",
                completedAt = null,
                updatedAt = NOW_ISO,
            )
        }
        confirmVerified(dao)
    }

    @Test
    fun `날짜는 오늘이 아니라 넘긴 plannedFor로 건다`() = runTest {
        coEvery { dao.transitionStatusOfPlannedParent(any(), any(), any(), any(), any(), any()) } returns null

        repository.setDone("a", DAY.minusDays(1), isDone = true)

        coVerify(exactly = 1) {
            dao.transitionStatusOfPlannedParent(id = "a", day = "2026-10-04", from = any(), to = any(), completedAt = any(), updatedAt = any())
        }
    }

    @Test
    fun `바뀐 행이 없으면 false를 돌려준다`() = runTest {
        coEvery { dao.transitionStatusOfPlannedParent(any(), any(), any(), any(), any(), any()) } returns null

        assertThat(repository.setDone("a", DAY, isDone = true)).isFalse()
    }

    @Test
    fun `전이된 행이 있으면 true를 돌려준다`() = runTest {
        coEvery { dao.transitionStatusOfPlannedParent(any(), any(), any(), any(), any(), any()) } returns row("a")

        assertThat(repository.setDone("a", DAY, isDone = true)).isTrue()
    }

    @Test
    fun `쓰기 실패는 삼키지 않고 던진다`() = runTest {
        coEvery { dao.transitionStatusOfPlannedParent(any(), any(), any(), any(), any(), any()) } throws IllegalStateException("disk")

        val error = runCatching { repository.setDone("a", DAY, isDone = true) }.exceptionOrNull()

        assertThat(error).isInstanceOf(IllegalStateException::class.java)
    }

    @Test
    fun `상세는 상위 행과 하위 행을 옮겨 담고 하위 순서를 지킨다`() = runTest {
        coEvery { dao.getTask("a") } returns row("a", status = "done", memo = "메모", remindAt = "2026-10-05T04:00:00.000Z", focusedSeconds = 90)
        every { dao.observeSubtasks("a") } returns flowOf(
            listOf(
                row("s1", parentId = "a", status = "done", estimatedMinutes = 10, focusedSeconds = 30, completedAt = "2026-10-05T02:00:00.000Z"),
                row("s2", parentId = "a"),
            ),
        )

        val detail = repository.getTaskDetail("a")!!

        assertThat(detail.isDone).isTrue()
        assertThat(detail.memo).isEqualTo("메모")
        assertThat(detail.remindAt).isEqualTo(Instant.parse("2026-10-05T04:00:00Z"))
        assertThat(detail.plannedFor).isEqualTo(DAY)
        assertThat(detail.focusedSeconds).isEqualTo(90)
        assertThat(detail.subtasks.map { it.id }).containsExactly("s1", "s2").inOrder()
        assertThat(detail.subtasks[0].isDone).isTrue()
        assertThat(detail.subtasks[0].estimatedMinutes).isEqualTo(10)
        assertThat(detail.subtasks[0].focusedSeconds).isEqualTo(30)
        assertThat(detail.subtasks[0].completedAt).isEqualTo(Instant.parse("2026-10-05T02:00:00Z"))
        assertThat(detail.subtasks[1].isDone).isFalse()
    }

    @Test
    fun `상세는 지워진 행과 보관된 행과 하위 행에서 null이다`() = runTest {
        coEvery { dao.getTask("ghost") } returns null
        coEvery { dao.getTask("archived") } returns row("archived", status = "archived")
        coEvery { dao.getTask("child") } returns row("child", parentId = "a")
        every { dao.observeSubtasks(any()) } returns flowOf(emptyList())

        assertThat(repository.getTaskDetail("ghost")).isNull()
        assertThat(repository.getTaskDetail("archived")).isNull()
        assertThat(repository.getTaskDetail("child")).isNull()
    }

    @Test
    fun `하위 추가는 부모의 샘플 표식과 배정일을 물려받고 형제 슬롯과 낮은 중요도로 쓴다`() = runTest {
        coEvery { dao.getTask("p") } returns row("p", isSample = true, plannedFor = "2026-10-04")
        coEvery { dao.nextSortOrder("p") } returns 3072
        val saved = slot<TaskEntity>()
        coEvery { dao.upsert(capture(saved)) } returns Unit

        val id = repository.addSubtask("p", "새 하위")

        val entity = saved.captured
        assertThat(id).isEqualTo(entity.id)
        assertThat(UUID.fromString(entity.id).toString()).isEqualTo(entity.id)
        assertThat(entity.title).isEqualTo("새 하위")
        assertThat(entity.parentId).isEqualTo("p")
        assertThat(entity.isSample).isTrue()
        assertThat(entity.plannedFor).isEqualTo("2026-10-04")
        assertThat(entity.sortOrder).isEqualTo(3072)
        assertThat(entity.importance).isEqualTo(3)
        assertThat(entity.status).isEqualTo("active")
        assertThat(entity.createdAt).isEqualTo(NOW_ISO)
        assertThat(entity.updatedAt).isEqualTo(NOW_ISO)
        coVerifyOrder {
            dao.getTask("p")
            dao.nextSortOrder("p")
            dao.upsert(any())
        }
    }

    @Test
    fun `부모가 없으면 하위를 추가하지 않고 null을 돌려준다`() = runTest {
        coEvery { dao.getTask("ghost") } returns null

        assertThat(repository.addSubtask("ghost", "새 하위")).isNull()
        coVerify(exactly = 0) { dao.upsert(any()) }
    }

    @Test
    fun `지난 알림 시각은 false를 돌려주고 쓰지 않는다`() = runTest {
        val accepted = repository.setRemindAt("a", Instant.parse("2026-10-05T02:59:59Z"))

        assertThat(accepted).isFalse()
        coVerify(exactly = 0) { dao.setRemindAt(any(), any(), any()) }
    }

    @Test
    fun `알림 시각은 UTC 밀리초 문자열로 쓰고 비우면 null을 쓴다`() = runTest {
        coEvery { dao.setRemindAt(any(), any(), any()) } returns Unit

        assertThat(repository.setRemindAt("a", Instant.parse("2026-10-05T04:00:00Z"))).isTrue()
        assertThat(repository.setRemindAt("a", null)).isTrue()

        coVerify(exactly = 1) { dao.setRemindAt("a", "2026-10-05T04:00:00.000Z", NOW_ISO) }
        coVerify(exactly = 1) { dao.setRemindAt("a", null, NOW_ISO) }
    }

    @Test
    fun `하위 완료는 상태를 쓴 뒤 부모 연쇄 완료를 부른다`() = runTest {
        coEvery { dao.setStatus(any(), any(), any(), any()) } returns Unit
        coEvery { dao.completeParentIfSubtasksDone(any(), any(), any()) } returns 1

        repository.setSubtaskDone("s", isDone = true)

        coVerifyOrder {
            dao.setStatus(id = "s", status = "done", completedAt = NOW_ISO, updatedAt = NOW_ISO)
            dao.completeParentIfSubtasksDone(subtaskId = "s", completedAt = NOW_ISO, updatedAt = NOW_ISO)
        }
    }

    @Test
    fun `하위 되돌리기는 완료 시각을 비우고 연쇄를 부르지 않는다`() = runTest {
        coEvery { dao.setStatus(any(), any(), any(), any()) } returns Unit

        repository.setSubtaskDone("s", isDone = false)

        coVerify(exactly = 1) { dao.setStatus(id = "s", status = "active", completedAt = null, updatedAt = NOW_ISO) }
        coVerify(exactly = 0) { dao.completeParentIfSubtasksDone(any(), any(), any()) }
    }

    @Test
    fun `내용 수정은 편집 시각과 수정 시각에 같은 now를 쓴다`() = runTest {
        coEvery { dao.updateDetails(any(), any(), any(), any(), any(), any()) } returns Unit

        repository.updateDetails("a", title = "제목", memo = null, estimatedMinutes = 25)

        coVerify(exactly = 1) {
            dao.updateDetails(id = "a", title = "제목", memo = null, estimatedMinutes = 25, editedAt = NOW_ISO, updatedAt = NOW_ISO)
        }
    }

    @Test
    fun `하위 제목 수정도 편집 시각과 수정 시각에 같은 now를 쓴다`() = runTest {
        coEvery { dao.updateTitle(any(), any(), any(), any()) } returns Unit

        repository.updateSubtaskTitle("s", "새 제목")

        coVerify(exactly = 1) { dao.updateTitle(id = "s", title = "새 제목", editedAt = NOW_ISO, updatedAt = NOW_ISO) }
    }

    @Test
    fun `삭제는 하위까지 soft delete로 지운다`() = runTest {
        coEvery { dao.softDeleteWithSubtasks(any(), any(), any()) } returns Unit

        repository.delete("a")

        coVerify(exactly = 1) { dao.softDeleteWithSubtasks("a", deletedAt = NOW_ISO, updatedAt = NOW_ISO) }
    }

    private fun row(
        id: String,
        status: String = "active",
        estimatedMinutes: Int? = null,
        parentId: String? = null,
        plannedFor: String? = "2026-10-05",
        memo: String? = null,
        remindAt: String? = null,
        focusedSeconds: Int = 0,
        completedAt: String? = null,
        isSample: Boolean = false,
    ) = TaskEntity(
        id = id,
        title = id,
        memo = memo,
        estimatedMinutes = estimatedMinutes,
        plannedFor = plannedFor,
        status = status,
        parentId = parentId,
        sortOrder = 1024,
        createdAt = "2026-10-01T00:00:00.000Z",
        updatedAt = "2026-10-01T00:00:00.000Z",
        remindAt = remindAt,
        focusedSeconds = focusedSeconds,
        completedAt = completedAt,
        isSample = isSample,
    )
}
