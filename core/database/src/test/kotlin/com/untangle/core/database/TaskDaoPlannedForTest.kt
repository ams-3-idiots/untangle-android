package com.untangle.core.database

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
internal class TaskDaoPlannedForTest : TaskDaoTestBase() {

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

    @Test
    fun getActiveParentsPlannedBetween_includesBothBoundaryDaysOnly() = runTest {
        seed(
            task(id = "before", plannedFor = "2026-06-04"),
            task(id = "first", plannedFor = DAY_OLD),
            task(id = "middle", plannedFor = DAY_PREV),
            task(id = "last", plannedFor = TODAY),
            task(id = "after", plannedFor = DAY_FUTURE),
            task(id = "unassigned", plannedFor = null),
        )

        val ids = dao.getActiveParentsPlannedBetween(DAY_OLD, TODAY).map { it.id }

        assertThat(ids).containsExactly("first", "middle", "last")
    }

    @Test
    fun getActiveParentsPlannedBetween_excludesDoneArchivedDeletedSampleAndChildRows() = runTest {
        seed(
            task(id = "live", plannedFor = DAY_PREV),
            task(id = "done", plannedFor = DAY_PREV, status = "done", completedAt = T1),
            task(id = "archived", plannedFor = DAY_PREV, status = "archived"),
            task(id = "deleted", plannedFor = DAY_PREV, deletedAt = T1),
            task(id = "sample", plannedFor = DAY_PREV).copy(isSample = true),
            task(id = "child", parentId = "live", plannedFor = DAY_PREV),
        )

        val ids = dao.getActiveParentsPlannedBetween(DAY_OLD, TODAY).map { it.id }

        assertThat(ids).containsExactly("live")
    }

    @Test
    fun getActiveUndatedParents_returnsOnlyActiveUndatedTopLevelRows() = runTest {
        seed(
            task(id = "live", plannedFor = null),
            task(id = "dated", plannedFor = TODAY),
            task(id = "done", plannedFor = null, status = "done", completedAt = T1),
            task(id = "archived", plannedFor = null, status = "archived"),
            task(id = "deleted", plannedFor = null, deletedAt = T1),
            task(id = "sample", plannedFor = null).copy(isSample = true),
            task(id = "child", parentId = "live", plannedFor = null),
        )

        assertThat(dao.getActiveUndatedParents().map { it.id }).containsExactly("live")
    }

    @Test
    fun getActiveUndatedParents_ordersByImportanceNullLastThenSortOrder() = runTest {
        seed(
            task(id = "iNull", plannedFor = null, importance = null, sortOrder = 1024),
            task(id = "i2b", plannedFor = null, importance = 2, sortOrder = 2048),
            task(id = "i2a", plannedFor = null, importance = 2, sortOrder = 1024),
            task(id = "i1", plannedFor = null, importance = 1, sortOrder = 1024),
        )

        assertThat(dao.getActiveUndatedParents().map { it.id })
            .containsExactly("i1", "i2a", "i2b", "iNull").inOrder()
    }
}
