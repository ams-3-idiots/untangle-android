package com.untangle.core.database

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
internal class TaskDaoTasksAmongTest : TaskDaoTestBase() {

    @Test
    fun observeTasksAmong_keepsLiveRowsOfAnyStatusAndFollowsDeleteAndRestore() = runTest {
        seed(
            task(id = "active"),
            task(id = "done", status = "done", completedAt = T1),
            task(id = "archived", status = "archived"),
            task(id = "deleted", deletedAt = T1),
            task(id = "notAsked"),
        )

        dao.observeTasksAmong(listOf("active", "done", "archived", "deleted", "missing")).test {
            assertThat(awaitItem().map { it.id }).containsExactly("active", "done", "archived")

            dao.softDeleteWithSubtasks("active", deletedAt = T1, updatedAt = T1)
            assertThat(awaitItem().map { it.id }).containsExactly("done", "archived")

            dao.upsert(task(id = "active"))
            assertThat(awaitItem().map { it.id }).containsExactly("active", "done", "archived")
        }
    }
}
