package com.untangle.core.database

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
internal class TaskDaoPlanDotsTest : TaskDaoTestBase() {

    private companion object {
        const val FROM = "2026-06-01"
        const val TO = "2026-06-07"
    }

    @Test
    fun observeDaysWithParents_yieldsDaysWithActiveOrDoneParents_onceEachInAscendingOrder() = runTest {
        seed(
            task(id = "onlyDone", plannedFor = "2026-06-05", status = "done", completedAt = T1),
            task(id = "mixedActive", plannedFor = "2026-06-03"),
            task(id = "mixedDone", plannedFor = "2026-06-03", status = "done", completedAt = T1),
            task(id = "onlyActive", plannedFor = "2026-06-02"),
            task(id = "dupA", plannedFor = "2026-06-04"),
            task(id = "dupB", plannedFor = "2026-06-04"),
        )

        assertThat(dao.observeDaysWithParents(FROM, TO).first())
            .containsExactly("2026-06-02", "2026-06-03", "2026-06-04", "2026-06-05")
            .inOrder()
    }

    @Test
    fun observeDaysWithParents_includesBothBoundaryDays() = runTest {
        seed(
            task(id = "first", plannedFor = FROM),
            task(id = "last", plannedFor = TO),
        )

        assertThat(dao.observeDaysWithParents(FROM, TO).first()).containsExactly(FROM, TO).inOrder()
    }

    @Test
    fun observeDaysWithParents_excludesArchivedDeletedChildUnassignedAndOutOfRangeRows() = runTest {
        seed(
            task(id = "archived", plannedFor = "2026-06-02", status = "archived"),
            task(id = "deleted", plannedFor = "2026-06-03", deletedAt = T1),
            task(id = "outsideParent", plannedFor = "2026-05-30"),
            task(id = "child", parentId = "outsideParent", plannedFor = "2026-06-04"),
            task(id = "unassigned", plannedFor = null),
            task(id = "before", plannedFor = "2026-05-31"),
            task(id = "after", plannedFor = "2026-06-08"),
        )

        assertThat(dao.observeDaysWithParents(FROM, TO).first()).isEmpty()
    }

    @Test
    fun observeDaysWithParents_afterTheOnlyParentCompletes_keepsTheDay() = runTest {
        seed(task(id = "p", plannedFor = "2026-06-02"))
        assertThat(dao.observeDaysWithParents(FROM, TO).first()).containsExactly("2026-06-02")

        dao.setStatus("p", status = "done", completedAt = T1, updatedAt = T1)

        assertThat(dao.observeDaysWithParents(FROM, TO).first()).containsExactly("2026-06-02")
    }
}
