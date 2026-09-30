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
internal class TaskDaoOnboardingCompletionTest : TaskDaoTestBase() {

    @Test
    fun subtaskOnly_isFalse() = runTest {
        seed(
            task(id = "parent", createdAt = T0),
            task(id = "child", parentId = "parent", createdAt = T1),
        )

        assertThat(dao.observeOwnTaskCreatedAfter(T0).first()).isFalse()
    }

    @Test
    fun sampleRow_isFalse() = runTest {
        seed(task(id = "sample", createdAt = T1).copy(isSample = true))

        assertThat(dao.observeOwnTaskCreatedAfter(T0).first()).isFalse()
    }

    @Test
    fun softDeletedRow_isFalse() = runTest {
        seed(task(id = "gone", createdAt = T1, deletedAt = E1))

        assertThat(dao.observeOwnTaskCreatedAfter(T0).first()).isFalse()
    }

    @Test
    fun createdAtNotAfterSince_isFalse() = runTest {
        seed(task(id = "atSince", createdAt = T1))

        assertThat(dao.observeOwnTaskCreatedAfter(T1).first()).isFalse()
    }

    @Test
    fun ownTaskCreatedAfterSince_isTrue() = runTest {
        seed(task(id = "own", createdAt = T1))

        assertThat(dao.observeOwnTaskCreatedAfter(T0).first()).isTrue()
    }
}
