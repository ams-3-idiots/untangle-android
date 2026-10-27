package com.untangle.feature.widget.data.repository

import com.google.common.truth.Truth.assertThat
import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.model.TaskEntity
import com.untangle.feature.widget.domain.model.WidgetCompletion
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.confirmVerified
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import java.io.IOException
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.util.TimeZone
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

class WidgetTasksRepositoryTest {

    private val taskDao = mockk<TaskDao>()
    private val crashReporter = mockk<CrashReporter>(relaxed = true)

    @Test
    fun load_readsToday_justBeforeMidnight() = runTest {
        val day = slot<String>()
        every { taskDao.observeActiveParents(capture(day)) } returns flowOf(emptyList())

        repositoryAt("2026-06-02T23:59:00").load()

        assertThat(day.captured).isEqualTo("2026-06-02")
    }

    @Test
    fun load_readsTheNextDay_atMidnight() = runTest {
        val day = slot<String>()
        every { taskDao.observeActiveParents(capture(day)) } returns flowOf(emptyList())

        repositoryAt("2026-06-03T00:00:00").load()

        assertThat(day.captured).isEqualTo("2026-06-03")
    }

    @Test
    fun load_countsEveryMatchingRow_notJustTheOnesAWidgetCanDraw() = runTest {
        every { taskDao.observeActiveParents(any()) } returns flowOf((1..17).map { row(id = "t$it") })

        val tasks = repositoryAt("2026-06-02T09:00:00").load()

        // 헤더 숫자는 화면이 그리는 줄 수와 무관하게 조건을 만족하는 행의 전체 개수다.
        assertThat(tasks).hasSize(17)
    }

    @Test
    fun load_isEmpty_whenNoRowMatches() = runTest {
        every { taskDao.observeActiveParents(any()) } returns flowOf(emptyList())

        val tasks = repositoryAt("2026-06-02T09:00:00").load()

        assertThat(tasks).isEmpty()
    }

    @Test
    fun load_readsTheStartTime_andKeepsTheRowWhoseStartTimeIsUnparseable() = runTest {
        every { taskDao.observeActiveParents(any()) } returns flowOf(
            listOf(
                row(id = "broken", plannedTime = "not-a-time"),
                row(id = "ok", plannedTime = "09:30"),
                row(id = "reminderOnly", remindAt = "2026-06-02T00:30:00.000Z"),
            ),
        )

        val tasks = repositoryAt("2026-06-02T09:00:00").load()

        assertThat(tasks.map { it.id }).containsExactly("broken", "ok", "reminderOnly").inOrder()
        assertThat(tasks.map { it.startTime }).containsExactly(null, LocalTime.of(9, 30), null).inOrder()
    }

    @Test
    fun observe_queryFailure_isRecordedAndResubscribedWithoutEndingTheStream() = runTest {
        val failure = IOException("disk")
        var calls = 0
        every { taskDao.observeActiveParents(any()) } returns flow {
            if (calls++ == 0) throw failure
            emit(listOf(row(id = "a")))
        }

        val tasks = repositoryAt("2026-06-02T09:00:00").observe().first()

        assertThat(tasks.map { it.id }).containsExactly("a")
        verify(exactly = 1) { crashReporter.recordException(failure) }
    }

    @Test
    fun load_queryFailure_propagatesWithoutRetryOrRecord() = runTest {
        val failure = IOException("disk")
        every { taskDao.observeActiveParents(any()) } returns flow { throw failure }

        val thrown = runCatching { repositoryAt("2026-06-02T09:00:00").load() }.exceptionOrNull()

        assertThat(thrown).isSameInstanceAs(failure)
        verify(exactly = 0) { crashReporter.recordException(any()) }
    }

    @Test
    fun markDone_writesStatusAndCompletedAtInOneGuardedCall() = runTest {
        var written: List<Any?>? = null
        coEvery { taskDao.transitionStatusOfPlannedParent(any(), any(), any(), any(), any(), any()) } answers {
            written = (0..5).map { arg<Any?>(it) }
            row(id = "a", estimatedMinutes = 45)
        }

        val applied = repositoryAt("2026-06-02T09:00:00").markDone("a")

        assertThat(applied?.sizeAtCreation).isEqualTo(45)
        val args = checkNotNull(written)
        assertThat(args[0]).isEqualTo("a")
        assertThat(args[1]).isEqualTo("2026-06-02")
        assertThat(args[2]).isEqualTo("active")
        assertThat(args[3]).isEqualTo("done")
        assertThat(args[4]).isEqualTo(args[5])
        assertThat(args[4]).isNotNull()
    }

    @Test
    fun markDone_reportsNoTransition_whenTheRowNoLongerMatches() = runTest {
        coEvery {
            taskDao.transitionStatusOfPlannedParent(any(), any(), any(), any(), any(), any())
        } returns null

        assertThat(repositoryAt("2026-06-02T09:00:00").markDone("a")).isNull()
    }

    @Test
    fun markDone_distinguishesARealTransitionWithoutAnEstimateFromNoTransition() = runTest {
        coEvery {
            taskDao.transitionStatusOfPlannedParent(any(), any(), any(), any(), any(), any())
        } returns row(id = "a", estimatedMinutes = null)

        val applied = repositoryAt("2026-06-02T09:00:00").markDone("a")

        assertThat(applied).isNotNull()
        assertThat(applied?.sizeAtCreation).isNull()
    }

    @Test
    fun markDone_carriesTheSampleFlagOfThePreTransitionRow() = runTest {
        coEvery {
            taskDao.transitionStatusOfPlannedParent(any(), any(), any(), any(), any(), any())
        } returns row(id = "a", isSample = true)

        val applied = repositoryAt("2026-06-02T09:00:00").markDone("a")

        assertThat(applied?.isSample).isTrue()
    }

    @Test
    fun load_carriesTheSampleFlag() = runTest {
        every { taskDao.observeActiveParents(any()) } returns flowOf(
            listOf(row(id = "s", isSample = true), row(id = "r")),
        )

        val tasks = repositoryAt("2026-06-02T09:00:00").load()

        assertThat(tasks.map { it.isSample }).containsExactly(true, false).inOrder()
    }

    @Test
    fun markDone_isTheOnlyWriteTheWidgetMakes() = runTest {
        coEvery {
            taskDao.transitionStatusOfPlannedParent(any(), any(), any(), any(), any(), any())
        } returns row(id = "a")

        repositoryAt("2026-06-02T09:00:00").markDone("a")

        coVerify(exactly = 1) {
            taskDao.transitionStatusOfPlannedParent("a", any(), any(), any(), any(), any())
        }
        confirmVerified(taskDao)
    }

    @Test
    fun loadInbox_dropsAnyStartTime_andKeepsEveryRowForTheHeaderCount() = runTest {
        every { taskDao.observeActiveUndatedParents() } returns flowOf(
            (1..17).map { row(id = "t$it", plannedTime = "09:30") },
        )

        val tasks = repositoryAt("2026-06-02T09:00:00").loadInbox()

        assertThat(tasks).hasSize(17)
        assertThat(tasks.map { it.startTime }.distinct()).containsExactly(null)
    }

    @Test
    fun markInboxDone_usesOnlyTheUndatedTransition_withOneTimestamp() = runTest {
        val completedAt = slot<String>()
        val updatedAt = slot<String>()
        coEvery {
            taskDao.completeUndatedParent("a", capture(completedAt), capture(updatedAt))
        } returns row(id = "a", estimatedMinutes = 20, isSample = true)

        val applied = repositoryAt("2026-06-02T09:00:00").markInboxDone("a")

        assertThat(applied).isEqualTo(WidgetCompletion(sizeAtCreation = 20, isSample = true))
        assertThat(completedAt.captured).isEqualTo(updatedAt.captured)
        coVerify(exactly = 1) { taskDao.completeUndatedParent("a", any(), any()) }
        confirmVerified(taskDao)
    }

    @Test
    fun markInboxDone_reportsNoTransition_whenTheRowGotADateOrIsDone() = runTest {
        coEvery { taskDao.completeUndatedParent(any(), any(), any()) } returns null

        assertThat(repositoryAt("2026-06-02T09:00:00").markInboxDone("a")).isNull()
    }

    @Test
    fun loadCalendarDay_at1230_keepsOnlyRowsNotYetEnded_withAnytimeLast_andNoSample() = runTest {
        // 내일·날짜 없는 할 일은 DAO 의 배정일 조건이 뺀다(`TaskDaoActiveParentsTest`). 순서도 DAO 의 것이다.
        every { taskDao.observeActiveParents("2026-06-02") } returns flowOf(
            listOf(
                row(id = "t1100", plannedTime = "11:00", estimatedMinutes = 30),
                row(id = "t1200", plannedTime = "12:00", estimatedMinutes = 60),
                row(id = "sample", plannedTime = "12:10", isSample = true),
                row(id = "t1500", plannedTime = "15:00"),
                row(id = "anytime"),
            ),
        )

        val repository = repositoryAt("2026-06-02T12:30:00")
        val tasks = repository.loadCalendarDay().tasks

        assertThat(tasks.map { it.id }).containsExactly("t1200", "t1500", "anytime").inOrder()
    }

    @Test
    fun loadCalendarDay_dropsEachRowAtItsStartPlusEstimate_orSixtyMinutesWithoutOne() = runTest {
        every { taskDao.observeActiveParents(any()) } returns flowOf(
            listOf(
                row(id = "estimated", plannedTime = "12:00", estimatedMinutes = 20),
                row(id = "zero", plannedTime = "12:30", estimatedMinutes = 0),
                row(id = "none", plannedTime = "12:40"),
            ),
        )

        suspend fun idsAt(time: String): List<String> {
            val repository = repositoryAt("2026-06-02T$time")
            return repository.loadCalendarDay().tasks.map { it.id }
        }

        // 소요시간 20분 → 12:20, 0분과 없음은 60분 → 13:30·13:40. 하위 할 일의 소요시간은 보지 않는다.
        assertThat(idsAt("12:19:59")).containsExactly("estimated", "zero", "none").inOrder()
        assertThat(idsAt("12:20:00")).containsExactly("zero", "none").inOrder()
        assertThat(idsAt("13:30:00")).containsExactly("none")
        assertThat(idsAt("13:40:00")).isEmpty()
    }

    @Test
    fun nextCalendarDayChangeMillis_isTheEarliestBlockEnd() = runTest {
        every { taskDao.observeActiveParents(any()) } returns flowOf(
            listOf(
                row(id = "t1200", plannedTime = "12:00", estimatedMinutes = 60),
                row(id = "t1230", plannedTime = "12:30", estimatedMinutes = 20),
                row(id = "anytime"),
            ),
        )

        val next = repositoryAt("2026-06-02T12:30:00").nextCalendarDayChangeMillis()

        assertThat(next).isEqualTo(Instant.parse("2026-06-02T12:50:00Z").toEpochMilli())
    }

    @Test
    fun nextCalendarDayChangeMillis_isMidnight_whenNoTimedRowRemains() = runTest {
        every { taskDao.observeActiveParents(any()) } returns flowOf(
            listOf(row(id = "ended", plannedTime = "08:00"), row(id = "anytime")),
        )

        val next = repositoryAt("2026-06-02T12:30:00").nextCalendarDayChangeMillis()

        assertThat(next).isEqualTo(Instant.parse("2026-06-03T00:00:00Z").toEpochMilli())
    }

    @Test
    fun observeCalendarDay_reemitsAtTheBlockEnd_withoutAWrite() = runTest {
        every { taskDao.observeActiveParents(any()) } returns flowOf(
            listOf(row(id = "t1200", plannedTime = "12:00", estimatedMinutes = 60), row(id = "anytime")),
        )
        val start = Instant.parse("2026-06-02T12:30:00Z")
        // 열린 Glance 세션은 시계를 다시 읽지 않는다 — 흐름이 가상 시간을 따라 스스로 다시 방출해야 한다.
        val repository = WidgetTasksRepository(taskDao, virtualClock(start), crashReporter)

        val emissions = repository.observeCalendarDay().take(2).toList()

        assertThat(emissions.map { emission -> emission.tasks.map { it.id } })
            .containsExactly(listOf("t1200", "anytime"), listOf("anytime")).inOrder()
        assertThat(testScheduler.currentTime).isEqualTo(30 * 60 * 1000L)
    }

    @Test
    fun observeCalendarDay_switchesTheDayAndItsRows_atMidnight() = runTest {
        every { taskDao.observeActiveParents("2026-06-02") } returns flowOf(listOf(row(id = "today")))
        every { taskDao.observeActiveParents("2026-06-03") } returns flowOf(listOf(row(id = "tomorrow")))
        val start = Instant.parse("2026-06-02T23:30:00Z")
        // 자정에 열려 있던 세션도 어제의 날짜와 언제든지 행을 들고 있지 않아야 한다.
        val repository = WidgetTasksRepository(taskDao, virtualClock(start), crashReporter)

        val emissions = repository.observeCalendarDay().take(2).toList()

        assertThat(emissions.map { it.day.toString() to it.tasks.map { task -> task.id } })
            .containsExactly("2026-06-02" to listOf("today"), "2026-06-03" to listOf("tomorrow")).inOrder()
        assertThat(testScheduler.currentTime).isEqualTo(30 * 60 * 1000L)
    }

    @Test
    fun nextCalendarDayChangeMillis_isInTheFuture_inTheRepeatedHourWhenDaylightSavingEnds() = runTest {
        every { taskDao.observeActiveParents(any()) } returns flowOf(
            listOf(row(id = "t0230", plannedTime = "02:30", estimatedMinutes = 20)),
        )
        // 베를린 2026-10-25 의 두 번째 02:30(+01:00). 앞쪽 오프셋의 02:50 은 00:50Z 로 이미 지났다.
        val repository = WidgetTasksRepository(
            taskDao,
            Clock.fixed(Instant.parse("2026-10-25T01:30:00Z"), ZoneId.of("Europe/Berlin")),
            crashReporter,
        )

        assertThat(repository.nextCalendarDayChangeMillis())
            .isEqualTo(Instant.parse("2026-10-25T01:50:00Z").toEpochMilli())
    }

    @Test
    fun observeCalendarDay_recalculatesWithTheWallClock_whenAskedAfterTheDeviceSlept() = runTest {
        every { taskDao.observeActiveParents(any()) } returns flowOf(
            listOf(row(id = "t1200", plannedTime = "12:00", estimatedMinutes = 60), row(id = "anytime")),
        )
        // 기기가 잠든 동안 벽시계만 간다 — `delay` 의 가상 시간은 그대로다.
        var slept = Duration.ZERO
        val clock = object : Clock() {
            override fun getZone(): ZoneId = ZoneId.of("UTC")
            override fun withZone(zone: ZoneId?): Clock = this
            override fun instant(): Instant = Instant.parse("2026-06-02T12:30:00Z").plus(slept)
        }
        val repository = WidgetTasksRepository(taskDao, clock, crashReporter)
        val emissions = mutableListOf<List<String>>()
        backgroundScope.launch {
            repository.observeCalendarDay().collect { emission -> emissions += emission.tasks.map { it.id } }
        }
        runCurrent()

        slept = Duration.ofMinutes(40)
        repository.recalculateCalendarDay()
        runCurrent()

        assertThat(emissions).containsExactly(listOf("t1200", "anytime"), listOf("anytime")).inOrder()
        assertThat(testScheduler.currentTime).isEqualTo(0)
    }

    @Test
    fun deviceClock_followsTheDeviceTimeZone_afterItChanges() {
        val original = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Seoul"))
            assertThat(DeviceClock.zone).isEqualTo(ZoneId.of("Asia/Seoul"))
            TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))
            assertThat(DeviceClock.zone).isEqualTo(ZoneId.of("America/New_York"))
        } finally {
            TimeZone.setDefault(original)
        }
    }

    private fun TestScope.virtualClock(start: Instant) = object : Clock() {
        override fun getZone(): ZoneId = ZoneId.of("UTC")
        override fun withZone(zone: ZoneId?): Clock = this
        override fun instant(): Instant = start.plusMillis(testScheduler.currentTime)
    }

    private fun repositoryAt(localDateTime: String) = WidgetTasksRepository(
        taskDao = taskDao,
        clock = Clock.fixed(Instant.parse("${localDateTime}Z"), ZoneId.of("UTC")),
        crashReporter = crashReporter,
    )

    private fun row(
        id: String,
        plannedTime: String? = null,
        remindAt: String? = null,
        estimatedMinutes: Int? = null,
        isSample: Boolean = false,
    ) = TaskEntity(
        id = id,
        title = "task-$id",
        plannedFor = "2026-06-02",
        sortOrder = 1024,
        createdAt = "2026-06-02T00:00:00.000Z",
        updatedAt = "2026-06-02T00:00:00.000Z",
        plannedTime = plannedTime,
        remindAt = remindAt,
        estimatedMinutes = estimatedMinutes,
        isSample = isSample,
    )
}
