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
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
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
