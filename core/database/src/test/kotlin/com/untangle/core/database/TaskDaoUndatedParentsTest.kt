package com.untangle.core.database

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 보관함 위젯의 읽기([TaskDao.observeActiveUndatedParents])와 쓰기([TaskDao.completeUndatedParent]). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
internal class TaskDaoUndatedParentsTest : TaskDaoTestBase() {

    @Test
    fun observeActiveUndatedParents_keepsOnlyActiveUndatedNonSampleParents() = runTest {
        seed(
            task(id = "undated", plannedFor = null),
            task(id = "dated", plannedFor = DAY),
            task(id = "datedTimed", plannedFor = DAY, plannedTime = "09:00"),
            task(id = "done", plannedFor = null, status = "done", completedAt = T1),
            task(id = "archived", plannedFor = null, status = "archived"),
            task(id = "deleted", plannedFor = null, deletedAt = T1),
            task(id = "sample", plannedFor = null).copy(isSample = true),
            task(id = "child", parentId = "undated", plannedFor = null),
        )

        assertThat(dao.observeActiveUndatedParents().first().map { it.id }).containsExactly("undated")
    }

    @Test
    fun observeActiveUndatedParents_ordersLikeTheInboxActiveBlock() = runTest {
        seed(
            task(id = "iNull", importance = null, plannedFor = null, sortOrder = 1024),
            task(id = "i3", importance = 3, plannedFor = null, sortOrder = 2048),
            task(id = "i2b", importance = 2, plannedFor = null, sortOrder = 5120),
            task(id = "i2a", importance = 2, plannedFor = null, sortOrder = 3072),
            task(id = "i1", importance = 1, plannedFor = null, sortOrder = 4096),
        )

        val order = dao.observeActiveUndatedParents().first().map { it.id }

        assertThat(order).containsExactly("iNull", "i3", "i2a", "i1", "i2b").inOrder()
        assertThat(dao.observeInbox(TODAY_START).first().map { it.id }).isEqualTo(order)
    }

    @Test
    fun observeActiveUndatedParents_isNotCapped_soItsLengthIsTheHeaderCount() = runTest {
        val many = (1..40).map { task(id = "t$it", plannedFor = null, sortOrder = it * 1024L) }
        seed(*many.toTypedArray())

        assertThat(dao.observeActiveUndatedParents().first()).hasSize(40)
    }

    @Test
    fun completeUndatedParent_writesDoneWithCompletedAt_andReturnsTheOriginalRowOnce() = runTest {
        seed(task(id = "p", plannedFor = null, estimatedMinutes = 30, editedAt = E0))

        val transitioned = dao.completeUndatedParent("p", completedAt = T1, updatedAt = T1, newEventId = ::newEventId)
        val duplicate = dao.completeUndatedParent("p", completedAt = E1, updatedAt = E1, newEventId = ::newEventId)

        assertThat(transitioned?.estimatedMinutes).isEqualTo(30)
        assertThat(duplicate).isNull()
        val row = checkNotNull(dao.getTask("p"))
        assertThat(row.status).isEqualTo("done")
        assertThat(row.completedAt).isEqualTo(T1)
        assertThat(row.updatedAt).isEqualTo(T1)
        assertThat(row.editedAt).isEqualTo(E0)
    }

    @Test
    fun completeUndatedParent_leavesDatedDoneDeletedAndChildRowsUntouched() = runTest {
        seed(
            task(id = "dated", plannedFor = DAY),
            task(id = "done", plannedFor = null, status = "done", completedAt = T0),
            task(id = "deleted", plannedFor = null, deletedAt = T0),
            task(id = "parent", plannedFor = null),
            task(id = "child", parentId = "parent", plannedFor = null),
        )

        listOf("dated", "done", "deleted", "child").forEach { id ->
            assertThat(dao.completeUndatedParent(id, completedAt = T1, updatedAt = T1, newEventId = ::newEventId)).isNull()
        }

        assertThat(rawColumn("dated", "status")).isEqualTo("active")
        assertThat(rawColumn("done", "completed_at")).isEqualTo(T0)
        assertThat(rawColumn("deleted", "status")).isEqualTo("active")
        assertThat(rawColumn("child", "status")).isEqualTo("active")
        assertThat(rawColumn("dated", "updated_at")).isEqualTo(T0)
    }

    @Test
    fun completeUndatedParent_completesOnlyTheParent_whenSubtasksRemain() = runTest {
        seed(
            task(id = "parent", plannedFor = null),
            task(id = "child", parentId = "parent", plannedFor = null),
        )

        assertThat(dao.completeUndatedParent("parent", completedAt = T1, updatedAt = T1, newEventId = ::newEventId)).isNotNull()

        assertThat(checkNotNull(dao.getTask("parent")).status).isEqualTo("done")
        assertThat(checkNotNull(dao.getTask("child")).status).isEqualTo("active")
    }
}
