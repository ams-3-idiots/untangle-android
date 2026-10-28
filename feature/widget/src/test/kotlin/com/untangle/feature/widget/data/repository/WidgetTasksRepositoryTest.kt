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
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Test

class WidgetTasksRepositoryTest {

    private val taskDao = mockk<TaskDao>()
    private val crashReporter = mockk<CrashReporter>(relaxed = true)
    private val repository = WidgetTasksRepository(taskDao, crashReporter)

    @Test
    fun observe_queryFailure_isRecordedAndResubscribedWithoutEndingTheStream() = runTest {
        val failure = IOException("disk")
        var calls = 0
        every { taskDao.observeActiveParents(any()) } returns flow {
            if (calls++ == 0) throw failure
            emit(listOf(row(id = "a")))
        }

        val tasks = repository.observeDayPlan(DAY).first()

        assertThat(tasks.map { it.id }).containsExactly("a")
        verify(exactly = 1) { crashReporter.recordException(failure) }
    }

    @Test
    fun markDone_writesStatusAndCompletedAtInOneGuardedCall() = runTest {
        var written: List<Any?>? = null
        coEvery { taskDao.transitionStatusOfPlannedParent(any(), any(), any(), any(), any(), any()) } answers {
            written = (0..5).map { arg<Any?>(it) }
            row(id = "a", estimatedMinutes = 45)
        }

        val applied = repository.markDayPlanTaskDone("a", DAY)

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

        assertThat(repository.markDayPlanTaskDone("a", DAY)).isNull()
    }

    @Test
    fun markDone_distinguishesARealTransitionWithoutAnEstimateFromNoTransition() = runTest {
        coEvery {
            taskDao.transitionStatusOfPlannedParent(any(), any(), any(), any(), any(), any())
        } returns row(id = "a", estimatedMinutes = null)

        val applied = repository.markDayPlanTaskDone("a", DAY)

        assertThat(applied).isNotNull()
        assertThat(applied?.sizeAtCreation).isNull()
    }

    @Test
    fun markDone_carriesTheSampleFlagOfThePreTransitionRow() = runTest {
        coEvery {
            taskDao.transitionStatusOfPlannedParent(any(), any(), any(), any(), any(), any())
        } returns row(id = "a", isSample = true)

        val applied = repository.markDayPlanTaskDone("a", DAY)

        assertThat(applied?.isSample).isTrue()
    }

    @Test
    fun markDone_isTheOnlyWriteTheWidgetMakes() = runTest {
        coEvery {
            taskDao.transitionStatusOfPlannedParent(any(), any(), any(), any(), any(), any())
        } returns row(id = "a")

        repository.markDayPlanTaskDone("a", DAY)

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

        val tasks = repository.loadInbox()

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

        val applied = repository.markInboxTaskDone("a")

        assertThat(applied).isEqualTo(WidgetCompletion(sizeAtCreation = 20, isSample = true))
        assertThat(completedAt.captured).isEqualTo(updatedAt.captured)
        coVerify(exactly = 1) { taskDao.completeUndatedParent("a", any(), any()) }
        confirmVerified(taskDao)
    }

    @Test
    fun markInboxDone_reportsNoTransition_whenTheRowGotADateOrIsDone() = runTest {
        coEvery { taskDao.completeUndatedParent(any(), any(), any()) } returns null

        assertThat(repository.markInboxTaskDone("a")).isNull()
    }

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

    private companion object {
        val DAY: LocalDate = LocalDate.parse("2026-06-02")
    }
}
