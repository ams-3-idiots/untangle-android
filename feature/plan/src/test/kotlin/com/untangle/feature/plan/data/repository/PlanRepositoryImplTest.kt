package com.untangle.feature.plan.data.repository

import com.google.common.truth.Truth.assertThat
import com.untangle.core.database.TransactionRunner
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.model.TaskEntity
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.confirmVerified
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test

private val DAY = LocalDate.of(2026, 10, 5)
private const val NOW_ISO = "2026-10-05T03:00:00.000Z"

class PlanRepositoryImplTest {

    private val dao: TaskDao = mockk()
    private val transactions: TransactionRunner = mockk()
    private val clock = Clock.fixed(Instant.parse("2026-10-05T03:00:00Z"), ZoneId.of("Asia/Seoul"))
    private val repository = PlanRepositoryImpl(dao, transactions, mockk(relaxed = true), clock)

    private var inTransaction = false
    private val callsInTransaction = mutableMapOf<String, Boolean>()
    private val upserted = mutableListOf<TaskEntity>()

    @Before
    fun setUp() {
        coEvery { transactions.run<Any?>(any()) } coAnswers {
            inTransaction = true
            try {
                firstArg<suspend () -> Any?>().invoke()
            } finally {
                inTransaction = false
            }
        }
        coEvery { dao.upsert(capture(upserted)) } coAnswers {
            callsInTransaction["upsert"] = inTransaction
        }
        coEvery { dao.nextSortOrder(null) } coAnswers {
            callsInTransaction["nextSortOrder"] = inTransaction
            2048L
        }
        coEvery { dao.setPlannedDateTime(any(), any(), any(), any()) } coAnswers {
            callsInTransaction["setPlannedDateTime"] = inTransaction
        }
    }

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
    fun `날짜 줄의 점은 범위 양끝 날짜 키로 조회해 날짜 집합으로 돌려준다`() = runTest {
        every { dao.observeDaysWithParents("2026-10-05", "2026-10-11") } returns flowOf(listOf("2026-10-05", "2026-10-07"))

        val days = repository.observeDaysWithTasks(DAY, DAY.plusDays(6)).first()

        assertThat(days).containsExactly(DAY, DAY.plusDays(2))
        verify(exactly = 1) { dao.observeDaysWithParents("2026-10-05", "2026-10-11") }
        confirmVerified(dao)
    }

    @Test
    fun `날짜로 읽을 수 없는 문자열은 점에서 버린다`() = runTest {
        every { dao.observeDaysWithParents(any(), any()) } returns flowOf(listOf("2026-10-05", "garbage", ""))

        assertThat(repository.observeDaysWithTasks(DAY, DAY.plusDays(6)).first()).containsExactly(DAY)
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
    fun `새 할 일은 한 트랜잭션 안에서 행을 넣고 날짜와 시각은 setPlannedDateTime으로 쓴다`() = runTest {
        val remindAt = Instant.parse("2026-10-05T05:00:00Z")

        val added = repository.addTask("제목", "메모", DAY.minusDays(4), LocalTime.of(14, 0), 30, remindAt)

        val entity = upserted.single()
        assertThat(added.id).isEqualTo(entity.id)
        assertThat(added.isReminderRejected).isFalse()
        assertThat(entity.title).isEqualTo("제목")
        assertThat(entity.memo).isEqualTo("메모")
        assertThat(entity.plannedFor).isNull()
        assertThat(entity.plannedTime).isNull()
        assertThat(entity.estimatedMinutes).isEqualTo(30)
        assertThat(entity.remindAt).isEqualTo("2026-10-05T05:00:00.000Z")
        assertThat(entity.importance).isEqualTo(3)
        assertThat(entity.sortOrder).isEqualTo(2048L)
        assertThat(entity.createdAt).isEqualTo(NOW_ISO)
        assertThat(entity.updatedAt).isEqualTo(NOW_ISO)
        coVerify(exactly = 1) { dao.setPlannedDateTime(entity.id, "2026-10-01", "14:00", NOW_ISO) }
        coVerify(exactly = 1) { transactions.run<Any?>(any()) }
        assertThat(callsInTransaction)
            .containsExactly("nextSortOrder", true, "upsert", true, "setPlannedDateTime", true)
            .inOrder()
    }

    @Test
    fun `시작 시각이 없으면 날짜만 쓴다`() = runTest {
        repository.addTask("제목", null, DAY, startTime = null, estimatedMinutes = null, remindAt = null)

        coVerify(exactly = 1) { dao.setPlannedDateTime(upserted.single().id, "2026-10-05", null, NOW_ISO) }
        assertThat(upserted.single().remindAt).isNull()
        assertThat(upserted.single().estimatedMinutes).isNull()
    }

    @Test
    fun `0시부터 23시 59분까지 모든 시작 시각을 고른 날의 HH mm으로 쓴다`() = runTest {
        val day = DAY.plusDays(3)

        for (minuteOfDay in 0 until 24 * 60) {
            repository.addTask("제목", null, day, LocalTime.of(minuteOfDay / 60, minuteOfDay % 60), null, null)
        }

        val expected = (0 until 24 * 60).map { "%02d:%02d".format(Locale.ROOT, it / 60, it % 60) }
        val written = mutableListOf<String?>()
        coVerify(exactly = 24 * 60) { dao.setPlannedDateTime(any(), "2026-10-08", captureNullable(written), NOW_ISO) }
        assertThat(written).containsExactlyElementsIn(expected).inOrder()
    }

    @Test
    fun `새벽 2시에도 오늘은 달력상 그날이다`() {
        val dawn = Clock.fixed(Instant.parse("2026-10-04T17:00:00Z"), ZoneId.of("Asia/Seoul"))

        assertThat(PlanRepositoryImpl(dao, transactions, mockk(relaxed = true), dawn).today()).isEqualTo(DAY)
    }

    @Test
    fun `지난 알림은 싣지 않고 거절을 돌려주지만 할 일은 만든다`() = runTest {
        val added = repository.addTask("제목", null, DAY, null, null, remindAt = Instant.parse("2026-10-05T02:59:59Z"))

        assertThat(added.isReminderRejected).isTrue()
        assertThat(upserted.single().remindAt).isNull()
        assertThat(added.id).isEqualTo(upserted.single().id)
        coVerify(exactly = 1) { dao.setPlannedDateTime(added.id, "2026-10-05", null, NOW_ISO) }
    }

    @Test
    fun `제목과 메모의 앞뒤 공백을 걷고 공백뿐인 메모는 비운다`() = runTest {
        repository.addTask("  제목  ", "  메모  ", DAY, null, null, null)
        repository.addTask("제목", "   ", DAY, null, null, null)

        assertThat(upserted.map { it.title }).containsExactly("제목", "제목")
        assertThat(upserted.map { it.memo }).containsExactly("메모", null).inOrder()
    }

    private fun row(
        id: String,
        status: String = "active",
        estimatedMinutes: Int? = null,
    ) = TaskEntity(
        id = id,
        title = id,
        estimatedMinutes = estimatedMinutes,
        plannedFor = "2026-10-05",
        status = status,
        sortOrder = 1024,
        createdAt = "2026-10-01T00:00:00.000Z",
        updatedAt = "2026-10-01T00:00:00.000Z",
    )
}
