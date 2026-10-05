package com.untangle.core.database

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
internal class TaskDaoPlannedTimeTest : TaskDaoTestBase() {

    @Test
    fun plannedTime_roundTripsThroughUpsert() = runTest {
        seed(task(id = "t", plannedTime = "14:30"))

        assertThat(dao.getTask("t")!!.plannedTime).isEqualTo("14:30")
    }

    @Test
    fun setPlannedDateTime_writesDateTimeAndStampTogether() = runTest {
        seed(
            task(id = "t", plannedFor = DAY_PREV, plannedTime = null, updatedAt = T0),
            task(id = "other", updatedAt = T0),
        )

        dao.setPlannedDateTime("t", plannedFor = TODAY, plannedTime = "14:30", updatedAt = T1)

        val row = dao.getTask("t")!!
        assertThat(row.plannedFor).isEqualTo(TODAY)
        assertThat(row.plannedTime).isEqualTo("14:30")
        assertThat(row.updatedAt).isEqualTo(T1)
        assertThat(dao.getTask("other")!!.updatedAt).isEqualTo(T0)
    }

    @Test
    fun setPlannedDateTime_rejectsATimeWithoutADateAndChangesNothing() = runTest {
        seed(task(id = "t", plannedFor = DAY, plannedTime = "10:00", updatedAt = T0))

        val failure = runCatching {
            dao.setPlannedDateTime("t", plannedFor = null, plannedTime = "10:00", updatedAt = T1)
        }.exceptionOrNull()

        assertThat(failure).isInstanceOf(IllegalArgumentException::class.java)
        val row = dao.getTask("t")!!
        assertThat(row.plannedFor).isEqualTo(DAY)
        assertThat(row.plannedTime).isEqualTo("10:00")
        assertThat(row.updatedAt).isEqualTo(T0)
    }

    @Test
    fun setPlannedDateTime_acceptsNullDateWithNullTime() = runTest {
        seed(task(id = "t", plannedFor = DAY, plannedTime = "10:00", updatedAt = T0))

        dao.setPlannedDateTime("t", plannedFor = null, plannedTime = null, updatedAt = T1)

        val row = dao.getTask("t")!!
        assertThat(row.plannedFor).isNull()
        assertThat(row.plannedTime).isNull()
        assertThat(row.updatedAt).isEqualTo(T1)
    }
}
