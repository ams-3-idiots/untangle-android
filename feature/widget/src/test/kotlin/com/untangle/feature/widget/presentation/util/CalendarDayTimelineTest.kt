package com.untangle.feature.widget.presentation.util

import com.google.common.truth.Truth.assertThat
import com.untangle.core.analytics.crash.api.CrashReporter
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.model.TaskEntity
import com.untangle.feature.widget.data.repository.WidgetTasksRepository
import io.mockk.every
import io.mockk.mockk
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.util.TimeZone
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

class CalendarDayTimelineTest {

    private val taskDao = mockk<TaskDao>()
    private val repository = WidgetTasksRepository(taskDao, mockk<CrashReporter>(relaxed = true))

    @Test
    fun load_at1230_keepsOnlyRowsNotYetEnded_withAnytimeFirst_andNoSample() = runTest {
        // 내일·날짜 없는 할 일은 DAO 의 배정일 조건이 뺀다(`TaskDaoActiveParentsTest`). 시각 있는 행의 순서는 DAO 의 것이다.
        every { taskDao.observeActiveParents("2026-06-02") } returns flowOf(
            listOf(
                row(id = "t1100", plannedTime = "11:00", estimatedMinutes = 30),
                row(id = "t1200", plannedTime = "12:00", estimatedMinutes = 60),
                row(id = "sample", plannedTime = "12:10", isSample = true),
                row(id = "t1500", plannedTime = "15:00"),
                row(id = "anytime"),
            ),
        )

        val timeline = timelineAt("2026-06-02T12:30:00")
        val tasks = timeline.load().tasks

        assertThat(tasks.map { it.id }).containsExactly("anytime", "t1200", "t1500").inOrder()
    }

    @Test
    fun load_dropsEachRowAtItsStartPlusEstimate_orSixtyMinutesWithoutOne() = runTest {
        every { taskDao.observeActiveParents(any()) } returns flowOf(
            listOf(
                row(id = "estimated", plannedTime = "12:00", estimatedMinutes = 20),
                row(id = "zero", plannedTime = "12:30", estimatedMinutes = 0),
                row(id = "none", plannedTime = "12:40"),
            ),
        )

        suspend fun idsAt(time: String): List<String> {
            val timeline = timelineAt("2026-06-02T$time")
            return timeline.load().tasks.map { it.id }
        }

        // 소요시간 20분 → 12:20, 0분과 없음은 60분 → 13:30·13:40. 하위 할 일의 소요시간은 보지 않는다.
        assertThat(idsAt("12:19:59")).containsExactly("estimated", "zero", "none").inOrder()
        assertThat(idsAt("12:20:00")).containsExactly("zero", "none").inOrder()
        assertThat(idsAt("13:30:00")).containsExactly("none")
        assertThat(idsAt("13:40:00")).isEmpty()
    }

    @Test
    fun nextChangeMillis_isTheEarliestBlockEnd() = runTest {
        every { taskDao.observeActiveParents(any()) } returns flowOf(
            listOf(
                row(id = "t1200", plannedTime = "12:00", estimatedMinutes = 60),
                row(id = "t1230", plannedTime = "12:30", estimatedMinutes = 20),
                row(id = "anytime"),
            ),
        )

        val next = timelineAt("2026-06-02T12:30:00").nextChangeMillis()

        assertThat(next).isEqualTo(Instant.parse("2026-06-02T12:50:00Z").toEpochMilli())
    }

    @Test
    fun nextChangeMillis_isMidnight_whenNoTimedRowRemains() = runTest {
        every { taskDao.observeActiveParents(any()) } returns flowOf(
            listOf(row(id = "ended", plannedTime = "08:00"), row(id = "anytime")),
        )

        val next = timelineAt("2026-06-02T12:30:00").nextChangeMillis()

        assertThat(next).isEqualTo(Instant.parse("2026-06-03T00:00:00Z").toEpochMilli())
    }

    @Test
    fun observe_reemitsAtTheBlockEnd_withoutAWrite() = runTest {
        every { taskDao.observeActiveParents(any()) } returns flowOf(
            listOf(row(id = "t1200", plannedTime = "12:00", estimatedMinutes = 60), row(id = "anytime")),
        )
        val start = Instant.parse("2026-06-02T12:30:00Z")
        // 열린 Glance 세션은 시계를 다시 읽지 않는다 — 흐름이 가상 시간을 따라 스스로 다시 방출해야 한다.
        val timeline = CalendarDayTimeline(repository, virtualClock(start))

        val emissions = timeline.observe().take(2).toList()

        assertThat(emissions.map { emission -> emission.tasks.map { it.id } })
            .containsExactly(listOf("anytime", "t1200"), listOf("anytime")).inOrder()
        assertThat(testScheduler.currentTime).isEqualTo(30 * 60 * 1000L)
    }

    @Test
    fun observe_switchesTheDayAndItsRows_atMidnight() = runTest {
        every { taskDao.observeActiveParents("2026-06-02") } returns flowOf(listOf(row(id = "today")))
        every { taskDao.observeActiveParents("2026-06-03") } returns flowOf(listOf(row(id = "tomorrow")))
        val start = Instant.parse("2026-06-02T23:30:00Z")
        // 자정에 열려 있던 세션도 어제의 날짜와 언제든지 행을 들고 있지 않아야 한다.
        val timeline = CalendarDayTimeline(repository, virtualClock(start))

        val emissions = timeline.observe().take(2).toList()

        assertThat(emissions.map { it.day.toString() to it.tasks.map { task -> task.id } })
            .containsExactly("2026-06-02" to listOf("today"), "2026-06-03" to listOf("tomorrow")).inOrder()
        assertThat(testScheduler.currentTime).isEqualTo(30 * 60 * 1000L)
    }

    @Test
    fun nextChangeMillis_isInTheFuture_inTheRepeatedHourWhenDaylightSavingEnds() = runTest {
        every { taskDao.observeActiveParents(any()) } returns flowOf(
            listOf(row(id = "t0230", plannedTime = "02:30", estimatedMinutes = 20)),
        )
        // 베를린 2026-10-25 의 두 번째 02:30(+01:00). 앞쪽 오프셋의 02:50 은 00:50Z 로 이미 지났다.
        val timeline = CalendarDayTimeline(
            repository,
            Clock.fixed(Instant.parse("2026-10-25T01:30:00Z"), ZoneId.of("Europe/Berlin")),
        )

        assertThat(timeline.nextChangeMillis())
            .isEqualTo(Instant.parse("2026-10-25T01:50:00Z").toEpochMilli())
    }

    @Test
    fun observe_recalculatesWithTheWallClock_whenAskedAfterTheDeviceSlept() = runTest {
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
        val timeline = CalendarDayTimeline(repository, clock)
        val emissions = mutableListOf<List<String>>()
        backgroundScope.launch {
            timeline.observe().collect { emission -> emissions += emission.tasks.map { it.id } }
        }
        runCurrent()

        slept = Duration.ofMinutes(40)
        timeline.recalculate()
        runCurrent()

        assertThat(emissions).containsExactly(listOf("anytime", "t1200"), listOf("anytime")).inOrder()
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

    private fun timelineAt(localDateTime: String) =
        CalendarDayTimeline(repository, Clock.fixed(Instant.parse("${localDateTime}Z"), ZoneId.of("UTC")))

    private fun row(
        id: String,
        plannedTime: String? = null,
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
        estimatedMinutes = estimatedMinutes,
        isSample = isSample,
    )
}
