package com.untangle.core.database

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 지난 기록 되돌아보기(Revisit)가 읽는 두 조회 — [TaskDao.lastRecordDay] 와
 * [TaskDao.getTasksPlannedFor].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
internal class TaskDaoRevisitTest : TaskDaoTestBase() {

    @Test
    fun lastRecordDay_picksTheMaxDayStrictlyBeforeToday() = runTest {
        seed(
            task(id = "oldest", plannedFor = DAY_OLDEST, sortOrder = 1024),
            task(id = "prev", plannedFor = DAY_PREV, sortOrder = 2048),
            task(id = "old", plannedFor = DAY_OLD, sortOrder = 3072),
        )

        assertThat(dao.lastRecordDay(TODAY)).isEqualTo(DAY_PREV)
    }

    @Test
    fun lastRecordDay_ignoresTodayAndFutureRows() = runTest {
        seed(
            task(id = "past", plannedFor = DAY_OLD, sortOrder = 1024),
            task(id = "today", plannedFor = TODAY, sortOrder = 2048),
            task(id = "future", plannedFor = DAY_FUTURE, sortOrder = 3072),
        )

        assertThat(dao.lastRecordDay(TODAY)).isEqualTo(DAY_OLD)
    }

    @Test
    fun lastRecordDay_excludesArchivedRows() = runTest {
        seed(
            task(id = "liveOld", plannedFor = DAY_OLD, status = "active", sortOrder = 1024),
            task(id = "archivedPrev", plannedFor = DAY_PREV, status = "archived", sortOrder = 2048),
        )

        assertThat(dao.lastRecordDay(TODAY)).isEqualTo(DAY_OLD)
    }

    @Test
    fun lastRecordDay_excludesSoftDeletedRows() = runTest {
        seed(
            task(id = "liveOld", plannedFor = DAY_OLD, sortOrder = 1024),
            task(id = "deletedPrev", plannedFor = DAY_PREV, sortOrder = 2048, deletedAt = T1),
        )

        assertThat(dao.lastRecordDay(TODAY)).isEqualTo(DAY_OLD)
    }

    @Test
    fun lastRecordDay_excludesChildRows() = runTest {
        seed(
            task(id = "parent", plannedFor = DAY_OLD, sortOrder = 1024),
            task(id = "child", parentId = "parent", plannedFor = DAY_PREV, sortOrder = 1024),
        )

        assertThat(dao.lastRecordDay(TODAY)).isEqualTo(DAY_OLD)
    }

    @Test
    fun lastRecordDay_ignoresUnassignedRows() = runTest {
        seed(task(id = "unassigned", plannedFor = null, sortOrder = 1024))

        assertThat(dao.lastRecordDay(TODAY)).isNull()
    }

    @Test
    fun lastRecordDay_isNullOnAnEmptyTable() = runTest {
        assertThat(dao.lastRecordDay(TODAY)).isNull()
    }

    @Test
    fun lastRecordDay_isNullWhenOnlyTodaysRowsExist() = runTest {
        seed(
            task(id = "t1", plannedFor = TODAY, status = "active", sortOrder = 1024),
            task(id = "t2", plannedFor = TODAY, status = "done", sortOrder = 2048),
        )

        assertThat(dao.lastRecordDay(TODAY)).isNull()
    }

    @Test
    fun getTasksPlannedFor_returnsOnlyThatDaysTopLevelRows() = runTest {
        seed(
            task(id = "onDay", plannedFor = DAY_PREV, sortOrder = 1024),
            task(id = "otherDay", plannedFor = DAY_OLD, sortOrder = 2048),
            task(id = "unassigned", plannedFor = null, sortOrder = 3072),
            task(id = "child", parentId = "onDay", plannedFor = DAY_PREV, sortOrder = 1024),
        )

        val ids = dao.getTasksPlannedFor(DAY_PREV).map { it.id }

        assertThat(ids).containsExactly("onDay")
    }

    @Test
    fun getTasksPlannedFor_excludesArchivedAndSoftDeleted() = runTest {
        seed(
            task(id = "live", plannedFor = DAY_PREV, status = "active", sortOrder = 1024),
            task(id = "archived", plannedFor = DAY_PREV, status = "archived", sortOrder = 2048),
            task(
                id = "deleted",
                plannedFor = DAY_PREV,
                status = "active",
                sortOrder = 3072,
                deletedAt = T1,
            ),
        )

        val ids = dao.getTasksPlannedFor(DAY_PREV).map { it.id }

        assertThat(ids).containsExactly("live")
    }

    @Test
    fun getTasksPlannedFor_ordersByImportanceNullLastThenSortOrder() = runTest {
        seed(
            task(id = "iNull", plannedFor = DAY_PREV, importance = null, sortOrder = 1024),
            task(id = "i3", plannedFor = DAY_PREV, importance = 3, sortOrder = 1024),
            task(id = "i2b", plannedFor = DAY_PREV, importance = 2, sortOrder = 2048),
            task(id = "i2a", plannedFor = DAY_PREV, importance = 2, sortOrder = 1024),
            task(id = "i1", plannedFor = DAY_PREV, importance = 1, sortOrder = 1024),
        )

        val ids = dao.getTasksPlannedFor(DAY_PREV).map { it.id }

        assertThat(ids).containsExactly("i1", "i2a", "i2b", "i3", "iNull").inOrder()
    }

    @Test
    fun getTasksPlannedFor_includesDoneRows() = runTest {
        seed(
            task(id = "act", plannedFor = DAY_PREV, status = "active", sortOrder = 1024),
            task(id = "fin", plannedFor = DAY_PREV, status = "done", sortOrder = 2048),
        )

        assertThat(dao.getTasksPlannedFor(DAY_PREV).map { it.id })
            .containsExactly("act", "fin").inOrder()
    }

    @Test
    fun getTasksPlannedFor_isEmptyForADayWithNoRows() = runTest {
        seed(task(id = "elsewhere", plannedFor = DAY_OLD, sortOrder = 1024))

        assertThat(dao.getTasksPlannedFor(DAY_PREV)).isEmpty()
    }
}
