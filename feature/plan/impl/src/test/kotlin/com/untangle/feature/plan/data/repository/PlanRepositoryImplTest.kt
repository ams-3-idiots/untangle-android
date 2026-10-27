package com.untangle.feature.plan.data.repository

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.database.TransactionRunner
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.model.PlanDayRow
import com.untangle.core.database.model.TaskEntity
import com.untangle.feature.plan.data.local.PlanPreferencesDataSource
import com.untangle.feature.plan.domain.model.DroppedAtWrite
import com.untangle.feature.plan.domain.model.EstimatedMinutesWrite
import com.untangle.feature.plan.domain.model.PlanDeletion
import com.untangle.feature.plan.domain.model.PlanListSection
import com.untangle.feature.plan.domain.model.PlanScheduleChange
import com.untangle.feature.plan.domain.model.PlanTaskSchedule
import com.untangle.feature.plan.domain.model.PlanViewMode
import com.untangle.feature.plan.domain.model.PlacedPlanTask
import com.untangle.feature.plan.domain.model.ReminderMove
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.confirmVerified
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test

private val DAY = LocalDate.of(2026, 10, 5)
private const val NOW_ISO = "2026-10-05T03:00:00.000Z"

class PlanRepositoryImplTest {

    private val dao: TaskDao = mockk()
    private val transactions: TransactionRunner = mockk()
    private val clock = Clock.fixed(Instant.parse("2026-10-05T03:00:00Z"), ZoneId.of("Asia/Seoul"))
    private val crashReporter: CrashReporter = mockk(relaxed = true)
    private val preferences: PlanPreferencesDataSource = mockk(relaxed = true)
    private val repository = PlanRepositoryImpl(dao, transactions, preferences, crashReporter, clock)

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
        coEvery { dao.setRemindAt(any(), any(), any()) } coAnswers {
            callsInTransaction["setRemindAt"] = inTransaction
        }
        coEvery { dao.setEstimatedMinutes(any(), any(), any(), any()) } coAnswers {
            callsInTransaction["setEstimatedMinutes"] = inTransaction
        }
        coEvery { dao.setDroppedAt(any(), any()) } coAnswers {
            callsInTransaction["setDroppedAt"] = inTransaction
        }
        coEvery { dao.clearDroppedAt(any()) } coAnswers {
            callsInTransaction["clearDroppedAt"] = inTransaction
        }
        coEvery { dao.getDroppedAt(any()) } coAnswers {
            callsInTransaction["getDroppedAt"] = inTransaction
            null
        }
    }

    @Test
    fun `오늘은 시계가 가리키는 날짜다`() {
        assertThat(repository.today()).isEqualTo(DAY)
    }

    @Test
    fun `하루를 읽을 때 그 날짜 키로 조회만 하고 어떤 쓰기도 하지 않는다`() = runTest {
        every { dao.observePlanDay("2026-10-05") } returns flowOf(listOf(PlanDayRow(row("a", estimatedMinutes = null), droppedAt = null)))

        val tasks = repository.observeDay(DAY).first()

        assertThat(tasks.single().id).isEqualTo("a")
        assertThat(tasks.single().estimatedMinutes).isNull()
        verify(exactly = 1) { dao.observePlanDay("2026-10-05") }
        confirmVerified(dao)
    }

    @Test
    fun `하루 관찰이 쿼리 실패로 끊겨도 기록하고 다시 구독해 값을 낸다`() = runTest {
        val failure = IOException("db")
        var calls = 0
        every { dao.observePlanDay("2026-10-05") } returns flow {
            if (calls++ == 0) throw failure
            emit(listOf(PlanDayRow(row("a"), droppedAt = null)))
        }

        val tasks = repository.observeDay(DAY).first()

        assertThat(tasks.single().id).isEqualTo("a")
        verify(exactly = 1) { crashReporter.recordException(failure) }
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
    fun `날짜 줄의 점 관찰이 쿼리 실패로 끊겨도 기록하고 다시 구독해 값을 낸다`() = runTest {
        val failure = IOException("db")
        var calls = 0
        every { dao.observeDaysWithParents(any(), any()) } returns flow {
            if (calls++ == 0) throw failure
            emit(listOf("2026-10-05"))
        }

        val days = repository.observeDaysWithTasks(DAY, DAY.plusDays(6)).first()

        assertThat(days).containsExactly(DAY)
        verify(exactly = 1) { crashReporter.recordException(failure) }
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

        assertThat(PlanRepositoryImpl(dao, transactions, mockk(relaxed = true), crashReporter, dawn).today()).isEqualTo(DAY)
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
    fun `날짜 없이 만든 할 일은 planned_for와 planned_time을 null로 쓴다`() = runTest {
        val added = repository.addTask("제목", null, null, null, 15, null)

        assertThat(upserted.single().plannedFor).isNull()
        coVerify(exactly = 1) { dao.setPlannedDateTime(added.id, null, null, NOW_ISO) }
    }

    @Test
    fun `제목과 메모의 앞뒤 공백을 걷고 공백뿐인 메모는 비운다`() = runTest {
        repository.addTask("  제목  ", "  메모  ", DAY, null, null, null)
        repository.addTask("제목", "   ", DAY, null, null, null)

        assertThat(upserted.map { it.title }).containsExactly("제목", "제목")
        assertThat(upserted.map { it.memo }).containsExactly("메모", null).inOrder()
    }

    @Test
    fun `놓기는 한 트랜잭션 안에서 날짜 시각 알림 소요시간 끌어 놓은 시각을 같은 now로 쓴다`() = runTest {
        givenPlaced(row("a", plannedTime = "14:00", remindAt = "2026-10-05T04:30:00.000Z", estimatedMinutes = 30))

        val placed = place(
            LocalTime.of(15, 0),
            day = DAY.plusDays(1),
            minutes = EstimatedMinutesWrite.Set(45),
            dropped = DroppedAtWrite.Stamp,
        )

        assertThat(placed!!.isReminderDropped).isFalse()
        coVerify(exactly = 1) { dao.setPlannedDateTime("a", "2026-10-06", "15:00", NOW_ISO) }
        coVerify(exactly = 1) { dao.setRemindAt("a", "2026-10-06T05:30:00.000Z", NOW_ISO) }
        coVerify(exactly = 1) { dao.setEstimatedMinutes("a", 45, NOW_ISO, NOW_ISO) }
        coVerify(exactly = 1) { dao.setDroppedAt("a", NOW_ISO) }
        coVerify(exactly = 1) { transactions.run<Any?>(any()) }
        assertThat(callsInTransaction)
            .containsExactly(
                "getTask", true,
                "getDroppedAt", true,
                "setPlannedDateTime", true,
                "setRemindAt", true,
                "setEstimatedMinutes", true,
                "setDroppedAt", true,
            )
            .inOrder()
    }

    @Test
    fun `30분 일찍 알림은 새 시작 시각의 30분 전으로 옮겨진다`() = runTest {
        givenPlaced(row("a", plannedTime = "14:00", remindAt = "2026-10-05T04:30:00.000Z"))

        place(LocalTime.of(16, 0))

        coVerify(exactly = 1) { dao.setRemindAt("a", "2026-10-05T06:30:00.000Z", NOW_ISO) }
    }

    @Test
    fun `새벽 1시 시작의 알림도 날짜가 바뀌어도 같은 간격으로 옮겨진다`() = runTest {
        givenPlaced(row("a", plannedFor = "2026-10-06", plannedTime = "01:00", remindAt = "2026-10-05T15:30:00.000Z"))

        place(LocalTime.of(2, 0), day = DAY.plusDays(2))

        coVerify(exactly = 1) { dao.setRemindAt("a", "2026-10-06T16:30:00.000Z", NOW_ISO) }
    }

    @Test
    fun `시작 00시 10분의 30분 일찍 알림은 새 시작의 전날 23시 40분으로 옮겨진다`() = runTest {
        givenPlaced(row("a", plannedFor = "2026-10-06", plannedTime = "00:10", remindAt = "2026-10-05T14:40:00.000Z"))

        place(LocalTime.of(0, 10), day = DAY.plusDays(3))

        coVerify(exactly = 1) { dao.setRemindAt("a", "2026-10-07T14:40:00.000Z", NOW_ISO) }
    }

    @Test
    fun `옮긴 알림이 지난 시각이면 null로 쓰고 알림이 빠졌다고 돌려준다`() = runTest {
        givenPlaced(row("a", plannedTime = "14:00", remindAt = "2026-10-05T04:30:00.000Z"))

        val placed = place(LocalTime.of(12, 20))

        assertThat(placed!!.isReminderDropped).isTrue()
        coVerify(exactly = 1) { dao.setRemindAt("a", null, NOW_ISO) }
        coVerify(exactly = 1) { dao.setPlannedDateTime("a", "2026-10-05", "12:20", NOW_ISO) }
    }

    @Test
    fun `시작 시각을 처음 주어도 알림을 쓰지 않는다`() = runTest {
        givenPlaced(row("a", plannedTime = null, remindAt = "2026-10-05T04:30:00.000Z"))

        val placed = place(LocalTime.of(14, 0))

        assertThat(placed!!.isReminderDropped).isFalse()
        coVerify(exactly = 1) { dao.setPlannedDateTime("a", "2026-10-05", "14:00", NOW_ISO) }
        coVerify(exactly = 0) { dao.setRemindAt(any(), any(), any()) }
    }

    @Test
    fun `시작 시각을 지워도 알림을 쓰지 않는다`() = runTest {
        givenPlaced(row("a", plannedTime = "14:00", remindAt = "2026-10-05T04:30:00.000Z"))

        val placed = place(start = null)

        assertThat(placed!!.isReminderDropped).isFalse()
        coVerify(exactly = 1) { dao.setPlannedDateTime("a", "2026-10-05", null, NOW_ISO) }
        coVerify(exactly = 0) { dao.setRemindAt(any(), any(), any()) }
    }

    @Test
    fun `알림이 없던 할 일은 옮겨도 알림이 새로 걸리지 않는다`() = runTest {
        givenPlaced(row("a", plannedTime = "14:00", remindAt = null))

        place(LocalTime.of(16, 0))

        coVerify(exactly = 0) { dao.setRemindAt(any(), any(), any()) }
    }

    @Test
    fun `시작 시각이 그대로면 지난 알림이어도 건드리지 않고 길이만 쓴다`() = runTest {
        givenPlaced(row("a", plannedTime = "11:00", remindAt = "2026-10-05T01:30:00.000Z", estimatedMinutes = 60))

        val placed = place(LocalTime.of(11, 0), minutes = EstimatedMinutesWrite.Set(90))

        assertThat(placed!!.isReminderDropped).isFalse()
        coVerify(exactly = 0) { dao.setRemindAt(any(), any(), any()) }
        coVerify(exactly = 1) { dao.setEstimatedMinutes("a", 90, NOW_ISO, NOW_ISO) }
    }

    @Test
    fun `분 아래 단위만 다른 시작 시각은 그대로인 시작으로 보고 알림을 옮기지 않는다`() = runTest {
        givenPlaced(row("a", plannedTime = "11:00", remindAt = "2026-10-05T01:30:00.000Z"))

        place(LocalTime.of(11, 0, 20))

        coVerify(exactly = 1) { dao.setPlannedDateTime("a", "2026-10-05", "11:00", NOW_ISO) }
        coVerify(exactly = 0) { dao.setRemindAt(any(), any(), any()) }
    }

    @Test
    fun `행의 날짜나 시작 시각이나 알림을 읽을 수 없으면 알림을 옮기지 않는다`() = runTest {
        val broken = listOf(
            row("a", plannedFor = null, plannedTime = "14:00", remindAt = "2026-10-05T04:30:00.000Z"),
            row("a", plannedFor = "내일", plannedTime = "14:00", remindAt = "2026-10-05T04:30:00.000Z"),
            row("a", plannedTime = "오후", remindAt = "2026-10-05T04:30:00.000Z"),
            row("a", plannedTime = "14:00", remindAt = "곧"),
        )

        for (row in broken) {
            givenPlaced(row)
            place(LocalTime.of(16, 0))
        }

        coVerify(exactly = broken.size) { dao.setPlannedDateTime("a", "2026-10-05", "16:00", NOW_ISO) }
        coVerify(exactly = 0) { dao.setRemindAt(any(), any(), any()) }
    }

    @Test
    fun `소요시간이 행의 값과 같으면 쓰지 않는다`() = runTest {
        for (stored in listOf(60, null)) {
            givenPlaced(row("a", estimatedMinutes = stored))
            place(LocalTime.of(9, 0), minutes = EstimatedMinutesWrite.Set(stored))
        }

        coVerify(exactly = 0) { dao.setEstimatedMinutes(any(), any(), any(), any()) }
    }

    @Test
    fun `소요시간은 Keep이면 행의 값과 상관없이 쓰지 않는다`() = runTest {
        for (stored in listOf(60, null)) {
            givenPlaced(row("a", estimatedMinutes = stored))
            place(LocalTime.of(9, 0), minutes = EstimatedMinutesWrite.Keep)
        }

        coVerify(exactly = 0) { dao.setEstimatedMinutes(any(), any(), any(), any()) }
    }

    @Test
    fun `소요시간이 행의 값과 다르면 편집 시각과 수정 시각에 now를 쓴다`() = runTest {
        givenPlaced(row("a", estimatedMinutes = null))
        place(LocalTime.of(9, 0), minutes = EstimatedMinutesWrite.Set(45))
        givenPlaced(row("a", estimatedMinutes = 45))
        place(LocalTime.of(9, 0), minutes = EstimatedMinutesWrite.Set(null))

        coVerify(exactly = 1) { dao.setEstimatedMinutes("a", 45, NOW_ISO, NOW_ISO) }
        coVerify(exactly = 1) { dao.setEstimatedMinutes("a", null, NOW_ISO, NOW_ISO) }
    }

    @Test
    fun `실행 취소는 지난 알림을 복원하고 다시 옮기면 미래 알림으로 되살린다`() = runTest {
        val original = row("a", plannedTime = "11:00", remindAt = "2026-10-05T01:50:00.123Z")
        givenPlaced(original)
        val before = requireNotNull(place(LocalTime.of(14, 0)))
        assertThat(before.remindAtBefore).isEqualTo(Instant.parse("2026-10-05T01:50:00.123Z"))
        givenPlaced(original.copy(plannedTime = "14:00", remindAt = "2026-10-05T04:50:00.123Z"))

        val restored = requireNotNull(place(before.startTimeBefore, reminder = ReminderMove.Restore(before.remindAtBefore)))

        assertThat(restored.isReminderDropped).isFalse()
        coVerify(exactly = 1) { dao.setRemindAt("a", "2026-10-05T01:50:00.123Z", NOW_ISO) }
        assertThat(callsInTransaction["setRemindAt"]).isTrue()
        givenPlaced(original)
        val movedAgain = requireNotNull(place(LocalTime.of(15, 0)))
        assertThat(movedAgain.isReminderDropped).isFalse()
        coVerify(exactly = 1) { dao.setRemindAt("a", "2026-10-05T05:50:00.123Z", NOW_ISO) }
    }

    @Test
    fun `실행 취소는 미래 알림과 알림 없음도 그대로 복원한다`() = runTest {
        givenPlaced(row("a", plannedTime = "16:00", remindAt = "2026-10-05T06:30:00.000Z"))

        val restored = requireNotNull(place(LocalTime.of(14, 0), reminder = ReminderMove.Restore(Instant.parse("2026-10-05T04:30:00Z"))))
        val cleared = requireNotNull(place(LocalTime.of(14, 0), reminder = ReminderMove.Restore(null)))

        assertThat(restored.isReminderDropped).isFalse()
        assertThat(cleared.isReminderDropped).isFalse()
        coVerify(exactly = 1) { dao.setRemindAt("a", "2026-10-05T04:30:00.000Z", NOW_ISO) }
        coVerify(exactly = 1) { dao.setRemindAt("a", null, NOW_ISO) }
    }

    @Test
    fun `실행 취소는 이동할 때 지워진 지난 알림도 복원한다`() = runTest {
        val original = row("a", plannedTime = "11:00", remindAt = "2026-10-05T01:50:00.000Z")
        givenPlaced(original)
        val before = requireNotNull(place(LocalTime.of(10, 0)))
        assertThat(before.isReminderDropped).isTrue()
        givenPlaced(original.copy(plannedTime = "10:00", remindAt = null))

        val restored = requireNotNull(place(before.startTimeBefore, reminder = ReminderMove.Restore(before.remindAtBefore)))

        assertThat(restored.isReminderDropped).isFalse()
        coVerify(exactly = 1) { dao.setRemindAt("a", "2026-10-05T01:50:00.000Z", NOW_ISO) }
    }

    @Test
    fun `놓기 전 값이 없던 행은 놓기 전 네 값을 null로 돌려준다`() = runTest {
        givenPlaced(row("a", plannedTime = null, remindAt = null, estimatedMinutes = null))

        val placed = place(LocalTime.of(15, 0))

        assertThat(placed).isEqualTo(PlacedPlanTask(isReminderDropped = false))
    }

    @Test
    fun `놓기는 쓰기 전 시작 시각 소요시간 알림 끌어 놓은 시각을 돌려준다`() = runTest {
        givenPlaced(row("a", plannedTime = "14:00", remindAt = "2026-10-05T04:30:00.000Z", estimatedMinutes = 30))
        coEvery { dao.getDroppedAt("a") } returns "2026-10-04T00:00:00.000Z"

        val placed = place(
            LocalTime.of(15, 0),
            minutes = EstimatedMinutesWrite.Set(45),
            dropped = DroppedAtWrite.Stamp,
        )

        assertThat(placed).isEqualTo(
            PlacedPlanTask(
                isReminderDropped = false,
                startTimeBefore = LocalTime.of(14, 0),
                estimatedMinutesBefore = 30,
                remindAtBefore = Instant.parse("2026-10-05T04:30:00Z"),
                droppedAtBefore = "2026-10-04T00:00:00.000Z",
            ),
        )
    }

    @Test
    fun `끌어 놓은 시각은 Keep이면 건드리지 않는다`() = runTest {
        givenPlaced(row("a"))

        place(LocalTime.of(9, 0), dropped = DroppedAtWrite.Keep)

        coVerify(exactly = 0) { dao.setDroppedAt(any(), any()) }
        coVerify(exactly = 0) { dao.clearDroppedAt(any()) }
    }

    @Test
    fun `끌어 놓은 시각은 받은 값을 그대로 쓰고 null이면 지운다`() = runTest {
        givenPlaced(row("a"))

        place(LocalTime.of(9, 0), dropped = DroppedAtWrite.Set("2026-10-04T00:00:00.000Z"))
        place(LocalTime.of(9, 0), dropped = DroppedAtWrite.Set(null))

        coVerify(exactly = 1) { dao.setDroppedAt("a", "2026-10-04T00:00:00.000Z") }
        coVerify(exactly = 1) { dao.setDroppedAt(any(), any()) }
        coVerify(exactly = 1) { dao.clearDroppedAt("a") }
    }

    @Test
    fun `행이 없으면 아무것도 쓰지 않고 null을 돌려준다`() = runTest {
        coEvery { dao.getTask("ghost") } returns null

        val placed = place(LocalTime.of(9, 0), dropped = DroppedAtWrite.Stamp, id = "ghost")

        assertThat(placed).isNull()
        coVerify(exactly = 1) { dao.getTask("ghost") }
        confirmVerified(dao)
    }

    @Test
    fun `놓기 쓰기 실패는 삼키지 않고 던진다`() = runTest {
        givenPlaced(row("a"))
        coEvery { dao.setPlannedDateTime(any(), any(), any(), any()) } throws IllegalStateException("disk")

        val error = runCatching { place(LocalTime.of(9, 0), dropped = DroppedAtWrite.Stamp) }.exceptionOrNull()

        assertThat(error).isInstanceOf(IllegalStateException::class.java)
        coVerify(exactly = 0) { dao.setDroppedAt(any(), any()) }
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
    fun `날짜 없는 부모 아래 하위 추가는 논리적 오늘을 배정일로 쓴다`() = runTest {
        coEvery { dao.getTask("p") } returns row("p", plannedFor = null)
        coEvery { dao.nextSortOrder("p") } returns 1024
        val saved = slot<TaskEntity>()
        coEvery { dao.upsert(capture(saved)) } returns Unit

        repository.addSubtask("p", "새 하위")

        assertThat(saved.captured.plannedFor).isEqualTo("2026-10-05")
    }

    @Test
    fun `부모가 없으면 하위를 추가하지 않고 null을 돌려준다`() = runTest {
        coEvery { dao.getTask("ghost") } returns null

        assertThat(repository.addSubtask("ghost", "새 하위")).isNull()
        coVerify(exactly = 0) { dao.upsert(any()) }
    }

    @Test
    fun `일정 저장은 날짜와 시각과 알림을 한 트랜잭션에서 같은 now로 쓴다`() = runTest {
        coEvery { dao.getTask("a") } returns row("a")
        coEvery { dao.setRemindAt(any(), any(), any()) } coAnswers {
            callsInTransaction["setRemindAt"] = inTransaction
        }

        val accepted = repository.setSchedule("a", DAY.plusDays(1), LocalTime.of(9, 30), Instant.parse("2026-10-06T00:00:00Z"))

        assertThat(accepted).isTrue()
        assertThat(callsInTransaction).containsAtLeast("setPlannedDateTime", true, "setRemindAt", true)
        coVerify(exactly = 1) { dao.setPlannedDateTime("a", "2026-10-06", "09:30", NOW_ISO) }
        coVerify(exactly = 1) { dao.setRemindAt("a", "2026-10-06T00:00:00.000Z", NOW_ISO) }
    }

    @Test
    fun `일정 저장은 시각이 없으면 planned_time을, 알림이 없으면 remind_at을 null로 쓴다`() = runTest {
        coEvery { dao.getTask("a") } returns row("a")
        coEvery { dao.setRemindAt(any(), any(), any()) } returns Unit

        assertThat(repository.setSchedule("a", DAY, null, null)).isTrue()

        coVerify(exactly = 1) { dao.setPlannedDateTime("a", "2026-10-05", null, NOW_ISO) }
        coVerify(exactly = 1) { dao.setRemindAt("a", null, NOW_ISO) }
    }

    @Test
    fun `날짜를 지운 일정 저장은 planned_for와 planned_time과 remind_at을 한 트랜잭션에서 null로 쓴다`() = runTest {
        coEvery { dao.getTask("a") } returns row("a")
        assertThat(repository.setSchedule("a", null, null, null)).isTrue()

        assertThat(callsInTransaction).containsAtLeast("setPlannedDateTime", true, "setRemindAt", true)
        coVerify(exactly = 1) { dao.setPlannedDateTime("a", null, null, NOW_ISO) }
        coVerify(exactly = 1) { dao.setRemindAt("a", null, NOW_ISO) }
    }

    @Test
    fun `저장된 값과 다른 지난 알림은 날짜와 시각만 쓰고 알림은 null로 쓰며 false를 돌려준다`() = runTest {
        coEvery { dao.getTask("a") } returns row("a", remindAt = "2026-10-05T05:00:00.000Z")
        coEvery { dao.setRemindAt(any(), any(), any()) } returns Unit

        val accepted = repository.setSchedule("a", DAY, LocalTime.NOON, Instant.parse("2026-10-05T02:59:59Z"))

        assertThat(accepted).isFalse()
        coVerify(exactly = 1) { dao.setPlannedDateTime("a", "2026-10-05", "12:00", NOW_ISO) }
        coVerify(exactly = 1) { dao.setRemindAt("a", null, NOW_ISO) }
    }

    @Test
    fun `저장된 값과 같은 지난 알림은 그대로 쓰고 true를 돌려준다`() = runTest {
        coEvery { dao.getTask("a") } returns row("a", remindAt = "2026-10-05T02:59:59.000Z")
        coEvery { dao.setRemindAt(any(), any(), any()) } returns Unit

        val accepted = repository.setSchedule("a", DAY.plusDays(1), null, Instant.parse("2026-10-05T02:59:59Z"))

        assertThat(accepted).isTrue()
        coVerify(exactly = 1) { dao.setPlannedDateTime("a", "2026-10-06", null, NOW_ISO) }
        coVerify(exactly = 1) { dao.setRemindAt("a", "2026-10-05T02:59:59.000Z", NOW_ISO) }
    }

    @Test
    fun `일괄 일정 저장은 모든 행을 한 트랜잭션에서 같은 now로 쓰고 행마다 제 알림과 쓰기 전 일정을 돌려준다`() = runTest {
        val writtenInTransaction = mutableListOf<Boolean>()
        coEvery { dao.getTask("a") } returns row("a", plannedTime = "11:00", remindAt = "2026-10-05T01:50:00.000Z")
        coEvery { dao.getTask("b") } returns row("b", plannedFor = null)
        coEvery { dao.getTask("gone") } returns null
        coEvery { dao.setPlannedDateTime(any(), any(), any(), any()) } coAnswers { writtenInTransaction += inTransaction }
        coEvery { dao.setRemindAt(any(), any(), any()) } coAnswers { writtenInTransaction += inTransaction }

        val rejected = repository.setSchedules(
            listOf(
                PlanTaskSchedule("a", DAY.plusDays(1), LocalTime.of(9, 30), Instant.parse("2026-10-06T00:00:00Z")),
                PlanTaskSchedule("b", DAY.plusDays(1), LocalTime.of(9, 30), null),
                PlanTaskSchedule("gone", DAY.plusDays(1), LocalTime.of(9, 30), null),
            ),
        )

        assertThat(rejected).containsExactly(
            PlanScheduleChange(PlanTaskSchedule("a", DAY, LocalTime.of(11, 0), Instant.parse("2026-10-05T01:50:00Z")), false),
            PlanScheduleChange(PlanTaskSchedule("b", null, null, null), false),
        ).inOrder()
        coVerify(exactly = 0) { dao.setPlannedDateTime("gone", any(), any(), any()) }
        coVerify(exactly = 1) { dao.setPlannedDateTime("a", "2026-10-06", "09:30", NOW_ISO) }
        coVerify(exactly = 1) { dao.setPlannedDateTime("b", "2026-10-06", "09:30", NOW_ISO) }
        coVerify(exactly = 1) { dao.setRemindAt("a", "2026-10-06T00:00:00.000Z", NOW_ISO) }
        coVerify(exactly = 1) { dao.setRemindAt("b", null, NOW_ISO) }
        assertThat(writtenInTransaction).containsExactly(true, true, true, true)
        coVerify(exactly = 1) { transactions.run<Any?>(any()) }
    }

    @Test
    fun `일괄 일정 저장은 저장된 값과 다른 지난 알림만 null로 쓰고 그 id를 돌려준다`() = runTest {
        val past = Instant.parse("2026-10-05T02:59:59Z")
        coEvery { dao.getTask("a") } returns row("a", remindAt = "2026-10-05T05:00:00.000Z")
        coEvery { dao.getTask("b") } returns row("b", remindAt = "2026-10-05T02:59:59.000Z")
        coEvery { dao.setRemindAt(any(), any(), any()) } returns Unit

        val rejected = repository.setSchedules(
            listOf(PlanTaskSchedule("a", DAY, LocalTime.NOON, past), PlanTaskSchedule("b", DAY, null, past)),
        )

        assertThat(rejected.filter { it.isReminderRejected }.map { it.before.id }).containsExactly("a")
        coVerify(exactly = 1) { dao.setPlannedDateTime("a", "2026-10-05", "12:00", NOW_ISO) }
        coVerify(exactly = 1) { dao.setRemindAt("a", null, NOW_ISO) }
        coVerify(exactly = 1) { dao.setPlannedDateTime("b", "2026-10-05", null, NOW_ISO) }
        coVerify(exactly = 1) { dao.setRemindAt("b", "2026-10-05T02:59:59.000Z", NOW_ISO) }
    }

    @Test
    fun `일괄 삭제는 남아 있는 할 일만 하위까지 한 트랜잭션에서 같은 시각으로 소프트 삭제하고 지운 할 일과 그 시각을 돌려준다`() = runTest {
        val writtenInTransaction = mutableListOf<Boolean>()
        coEvery { dao.getTask("a") } returns row("a")
        coEvery { dao.getTask("gone") } returns null
        coEvery { dao.getTask("b") } returns row("b")
        coEvery { dao.softDeleteWithSubtasks(any(), any(), any()) } coAnswers { writtenInTransaction += inTransaction }

        val deletion = repository.deleteAll(listOf("a", "gone", "b"))

        assertThat(deletion).isEqualTo(PlanDeletion(listOf("a", "b"), NOW_ISO))
        coVerify(exactly = 1) { dao.softDeleteWithSubtasks("a", NOW_ISO, NOW_ISO) }
        coVerify(exactly = 1) { dao.softDeleteWithSubtasks("b", NOW_ISO, NOW_ISO) }
        coVerify(exactly = 0) { dao.softDeleteWithSubtasks("gone", any(), any()) }
        assertThat(writtenInTransaction).containsExactly(true, true)
        coVerify(exactly = 1) { transactions.run<Any?>(any()) }
    }

    @Test
    fun `되살리기는 받은 삭제 시각으로 지운 행만 한 트랜잭션에서 되살리고 되살린 수를 돌려준다`() = runTest {
        val deletedAt = "2026-10-05T02:00:00.000Z"
        val writtenInTransaction = mutableListOf<Boolean>()
        coEvery { dao.getTaskIncludingDeleted("a") } returns row("a").copy(deletedAt = deletedAt)
        coEvery { dao.getTaskIncludingDeleted("other") } returns row("other").copy(deletedAt = "2026-10-05T01:00:00.000Z")
        coEvery { dao.getTaskIncludingDeleted("purged") } returns null
        coEvery { dao.restoreSoftDeleted(any(), any(), any()) } coAnswers { writtenInTransaction += inTransaction }

        val restored = repository.restoreAll(listOf("a", "other", "purged"), deletedAt)

        assertThat(restored).isEqualTo(1)
        coVerify(exactly = 1) { dao.restoreSoftDeleted("a", deletedAt, NOW_ISO) }
        coVerify(exactly = 1) { dao.restoreSoftDeleted(any(), any(), any()) }
        assertThat(writtenInTransaction).containsExactly(true)
        coVerify(exactly = 1) { transactions.run<Any?>(any()) }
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

    private fun givenPlaced(row: TaskEntity) {
        coEvery { dao.getTask(row.id) } coAnswers {
            callsInTransaction["getTask"] = inTransaction
            row
        }
    }

    private suspend fun place(
        start: LocalTime?,
        day: LocalDate = DAY,
        minutes: EstimatedMinutesWrite = EstimatedMinutesWrite.Keep,
        reminder: ReminderMove = ReminderMove.Shift,
        dropped: DroppedAtWrite = DroppedAtWrite.Keep,
        id: String = "a",
    ) = repository.placeTask(id, day, start, minutes, reminder, dropped)

    // 저장된 펼친 id를 실제 파일처럼 들고, 빼기 호출이 그 값을 바꾼다.
    private fun storedExpanded(vararg ids: String): MutableStateFlow<Set<String>> {
        val stored = MutableStateFlow(ids.toSet())
        every { preferences.expandedTaskIds } returns stored
        coEvery { preferences.removeExpandedTaskIds(any()) } answers { stored.value -= firstArg<Set<String>>() }
        return stored
    }

    @Test
    fun `펼친 카드가 없으면 tasks를 조회하지 않고 빈 집합을 낸다`() = runTest {
        storedExpanded()

        assertThat(repository.observeExpandedTaskIds().first()).isEmpty()
        verify(exactly = 0) { dao.observeActiveIdsAmong(any()) }
    }

    @Test
    fun `지워졌거나 완료된 id는 내지 않고 저장에서도 뺀다`() = runTest {
        val stored = storedExpanded("a", "deleted", "done")
        every { dao.observeActiveIdsAmong(any()) } answers { flowOf(firstArg<List<String>>().filter { it == "a" }) }

        assertThat(repository.observeExpandedTaskIds().first()).containsExactly("a")
        coVerify(exactly = 1) { preferences.removeExpandedTaskIds(setOf("deleted", "done")) }
        assertThat(stored.value).containsExactly("a")
    }

    @Test
    fun `관찰 중에 tasks에서 지워지거나 완료된 할 일은 그때 집합에서 빠지고 완료를 취소해도 돌아오지 않는다`() = runTest {
        val stored = storedExpanded("a", "b")
        val active = MutableStateFlow(setOf("a", "b"))
        every { dao.observeActiveIdsAmong(any()) } answers {
            val asked = firstArg<List<String>>()
            active.map { ids -> asked.filter { it in ids } }
        }

        repository.observeExpandedTaskIds().test {
            assertThat(awaitItem()).containsExactly("a", "b")

            // 서버 동기화나 다른 탭의 삭제도 같은 tasks 쓰기라 이 방출로 온다.
            active.value = setOf("b")
            assertThat(awaitItem()).containsExactly("b")
            assertThat(stored.value).containsExactly("b")

            active.value = emptySet()
            assertThat(awaitItem()).isEmpty()
            assertThat(stored.value).isEmpty()

            active.value = setOf("a", "b")
            expectNoEvents()
        }
        assertThat(stored.value).isEmpty()
    }

    @Test
    fun `저장에서 빼기가 실패해도 기록하고 거른 집합을 낸다`() = runTest {
        val failure = IOException("disk")
        every { preferences.expandedTaskIds } returns flowOf(setOf("a", "gone"))
        coEvery { preferences.removeExpandedTaskIds(any()) } throws failure
        every { dao.observeActiveIdsAmong(any()) } returns flowOf(listOf("a"))

        assertThat(repository.observeExpandedTaskIds().first()).containsExactly("a")
        verify(exactly = 1) { crashReporter.recordException(failure) }
    }

    @Test
    fun `펼침 쓰기와 보기·섹션 접힘은 기기 저장에 그대로 맡긴다`() = runTest {
        repository.setTaskExpanded("a", true)
        repository.setViewMode(PlanViewMode.LIST)
        repository.setListSectionCollapsed(PlanListSection.DONE, false)

        coVerify(exactly = 1) { preferences.setTaskExpanded("a", true) }
        coVerify(exactly = 1) { preferences.setViewMode(PlanViewMode.LIST) }
        coVerify(exactly = 1) { preferences.setListSectionCollapsed(PlanListSection.DONE, false) }
        confirmVerified(dao)
    }

    private fun row(
        id: String,
        status: String = "active",
        estimatedMinutes: Int? = null,
        parentId: String? = null,
        plannedFor: String? = "2026-10-05",
        plannedTime: String? = null,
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
        plannedTime = plannedTime,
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
