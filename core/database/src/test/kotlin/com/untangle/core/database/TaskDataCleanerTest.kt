package com.untangle.core.database

import com.google.common.truth.Truth.assertThat
import com.untangle.core.database.model.FocusRecordEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
internal class TaskDataCleanerTest : TaskDaoTestBase() {

    @Test
    fun clear_emptiesTasksAndFocusRecords() = runTest {
        seed(task(id = "p1", plannedFor = null), task(id = "c1", parentId = "p1"))
        db.focusRecordDao().insert(
            FocusRecordEntity(
                id = "r1",
                taskId = "c1",
                rootTaskId = "p1",
                startedAt = T0,
                endedAt = T1,
                seconds = 300,
                mode = "focus",
                sessionId = "session",
                createdAt = T1,
            ),
        )

        TaskDataCleaner(db).clear()

        assertThat(dao.observeHome(TODAY_START).first()).isEmpty()
        assertThat(dao.getAllIds()).isEmpty()
        assertThat(db.focusRecordDao().getByTask("c1")).isEmpty()
    }

    @Test
    fun clear_doesNotThrowWhenTheWipeFails() = runTest {
        // 닫힌 DB는 Room이 실제로 던지는 실패다.
        db.close()

        TaskDataCleaner(db).clear()
    }
}
