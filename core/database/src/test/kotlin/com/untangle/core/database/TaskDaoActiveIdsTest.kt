package com.untangle.core.database

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
internal class TaskDaoActiveIdsTest : TaskDaoTestBase() {

    @Test
    fun observeActiveIdsAmong_keepsOnlyActiveLiveRowsAmongTheGivenIds() = runTest {
        seed(
            task(id = "active"),
            task(id = "undated", plannedFor = null),
            task(id = "done", status = "done", completedAt = T1),
            task(id = "archived", status = "archived"),
            task(id = "deleted", deletedAt = T1),
            task(id = "notAsked"),
        )

        val ids = listOf("active", "undated", "done", "archived", "deleted", "missing")

        assertThat(dao.observeActiveIdsAmong(ids).first()).containsExactly("active", "undated")
    }

    @Test
    fun observeActiveIdsAmong_dropsAnIdOnceItIsSoftDeletedCompletedOrDeletedBySync() = runTest {
        seed(task(id = "a"), task(id = "b"), task(id = "c"))

        dao.observeActiveIdsAmong(listOf("a", "b", "c")).test {
            assertThat(awaitItem()).containsExactly("a", "b", "c")

            dao.softDeleteWithSubtasks("a", deletedAt = T1, updatedAt = T1)
            assertThat(awaitItem()).containsExactly("b", "c")

            dao.setStatus("b", status = "done", completedAt = T1, updatedAt = T1)
            assertThat(awaitItem()).containsExactly("c")

            // 동기화 내려받기는 서버가 지운 행을 deleted_at이 찬 채 upsert한다.
            dao.upsert(task(id = "c", deletedAt = E1, updatedAt = E1))
            assertThat(awaitItem()).isEmpty()
        }
    }
}
