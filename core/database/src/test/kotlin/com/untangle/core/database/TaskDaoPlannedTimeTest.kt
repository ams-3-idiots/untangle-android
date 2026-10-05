package com.untangle.core.database

import com.google.common.truth.Truth.assertThat
import com.untangle.core.database.model.MeasurementStatus
import com.untangle.core.database.model.PlannedTimeRefetchRelease
import com.untangle.core.database.model.TaskSyncStateEntity
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalTime

/** 시작 시각 쓰기와 재조회 표식 쿼리 가족. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
internal class TaskDaoPlannedTimeTest : TaskDaoTestBase() {

    @Test
    fun plannedTime_roundTripsThroughUpsert() = runTest {
        seed(task(id = "t", plannedTime = "14:30"))

        assertThat(dao.getTask("t")!!.plannedTime).isEqualTo("14:30")
    }

    @Test
    fun releaseRefetchMark_removesOnlyThatTasksMark() = runTest {
        seed(task(id = "a"), task(id = "b"))
        markForRefetch("a", "b")

        dao.releaseRefetchMark("a", PlannedTimeRefetchRelease.BATCH_READ)

        assertThat(dao.refetchMarkIds()).containsExactly("b")
    }

    @Test
    fun upsertingAMarkedRowKeepsItsMark() = runTest {
        seed(task(id = "t"))
        markForRefetch("t")

        dao.upsert(task(id = "t", title = "서버 값", plannedTime = "09:00"))

        assertThat(dao.refetchMarkIds()).containsExactly("t")
    }

    @Test
    fun deleteAll_takesTheRefetchMarksWithIt() = runTest {
        seed(task(id = "t"))
        markForRefetch("t")

        dao.deleteAll()

        assertThat(dao.refetchMarkIds()).isEmpty()
    }

    @Test
    fun setPlannedDateTime_writesDateTimeAndStampTogetherAndReleasesTheMark() = runTest {
        seed(
            task(id = "t", plannedFor = DAY_PREV, plannedTime = null, updatedAt = T0),
            task(id = "other", updatedAt = T0),
        )
        markForRefetch("t", "other")

        dao.setPlannedDateTime("t", plannedFor = TODAY, plannedTime = LocalTime.of(14, 30), updatedAt = T1)

        val row = dao.getTask("t")!!
        assertThat(row.plannedFor).isEqualTo(TODAY)
        assertThat(row.plannedTime).isEqualTo("14:30")
        assertThat(row.updatedAt).isEqualTo(T1)
        assertThat(dao.refetchMarkIds()).containsExactly("other")
        assertThat(dao.getTask("other")!!.updatedAt).isEqualTo(T0)
    }

    @Test
    fun setPlannedDateTime_storesOnlyHoursAndMinutes() = runTest {
        seed(task(id = "t"))

        dao.setPlannedDateTime("t", DAY, LocalTime.of(9, 5, 59, 123_000_000), T1)
        assertThat(dao.getTask("t")!!.plannedTime).isEqualTo("09:05")

        dao.setPlannedDateTime("t", DAY, LocalTime.MIDNIGHT, E1)
        assertThat(dao.getTask("t")!!.plannedTime).isEqualTo("00:00")
    }

    @Test
    fun setPlannedDateTime_rejectsATimeWithoutADateAndChangesNothing() = runTest {
        seed(task(id = "t", plannedFor = DAY, plannedTime = "10:00", updatedAt = T0))
        markForRefetch("t")

        val failure = runCatching {
            dao.setPlannedDateTime("t", plannedFor = null, plannedTime = LocalTime.of(10, 0), updatedAt = T1)
        }.exceptionOrNull()

        assertThat(failure).isInstanceOf(IllegalArgumentException::class.java)
        val row = dao.getTask("t")!!
        assertThat(row.plannedFor).isEqualTo(DAY)
        assertThat(row.plannedTime).isEqualTo("10:00")
        assertThat(row.updatedAt).isEqualTo(T0)
        assertThat(dao.refetchMarkIds()).containsExactly("t")
    }

    @Test
    fun setPlannedDateTime_acceptsNullDateWithNullTime() = runTest {
        seed(task(id = "t", plannedFor = DAY, plannedTime = "10:00", updatedAt = T0))
        markForRefetch("t")

        dao.setPlannedDateTime("t", plannedFor = null, plannedTime = null, updatedAt = T1)

        val row = dao.getTask("t")!!
        assertThat(row.plannedFor).isNull()
        assertThat(row.plannedTime).isNull()
        assertThat(row.updatedAt).isEqualTo(T1)
        assertThat(dao.refetchMarkIds()).isEmpty()
    }

    @Test
    fun applyPatchedPlannedTime_writesWhileMarkedKeepsUpdatedAtAndReleases() = runTest {
        seed(task(id = "t", plannedTime = null, updatedAt = T1))
        markForRefetch("t")

        dao.applyPatchedPlannedTime("t", "08:15")

        val row = dao.getTask("t")!!
        assertThat(row.plannedTime).isEqualTo("08:15")
        assertThat(row.updatedAt).isEqualTo(T1)
        assertThat(dao.refetchMarkIds()).isEmpty()
    }

    @Test
    fun applyPatchedPlannedTime_releasesTheMarkEvenWhenTheServerHasNoTime() = runTest {
        seed(task(id = "t", plannedTime = null))
        markForRefetch("t")

        dao.applyPatchedPlannedTime("t", null)

        assertThat(dao.getTask("t")!!.plannedTime).isNull()
        assertThat(dao.refetchMarkIds()).isEmpty()
    }

    @Test
    fun aUserWriteBetweenPatchAndResponseWinsAndTheRowIsPendingAgain() = runTest {
        seed(task(id = "t", plannedTime = null, updatedAt = T0))
        markForRefetch("t")
        // PATCH 는 T0 스탬프로 나갔고 서버가 받아들였다.
        db.taskSyncStateDao().upsert(
            TaskSyncStateEntity("t", MeasurementStatus.OBSERVABLE, lastServerRevision = 1L, syncedUpdatedAt = T0),
        )

        dao.setPlannedDateTime("t", plannedFor = DAY, plannedTime = LocalTime.of(18, 0), updatedAt = T1)
        dao.applyPatchedPlannedTime("t", "08:15")

        val row = dao.getTask("t")!!
        assertThat(row.plannedTime).isEqualTo("18:00")
        assertThat(row.updatedAt).isEqualTo(T1)
        assertThat(dao.getPendingSync(limit = 100).map { it.id }).containsExactly("t")
    }
}
