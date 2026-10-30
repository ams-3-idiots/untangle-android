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

        assertThat(dao.observeInbox(TODAY_START).first()).isEmpty()
        assertThat(dao.getAllIds()).isEmpty()
        assertThat(db.focusRecordDao().getByTask("c1")).isEmpty()
    }

    @Test
    fun clear_reportsFailureAndRollsBackBothTables() = runTest {
        seed(task(id = "p1"))
        db.focusRecordDao().insert(
            FocusRecordEntity(
                id = "r1", taskId = "p1", rootTaskId = "p1", startedAt = T0,
                endedAt = T1, seconds = 300, mode = "focus", sessionId = "session", createdAt = T1,
            ),
        )
        db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER reject_focus_cleanup BEFORE DELETE ON focus_records " +
                "BEGIN SELECT RAISE(ABORT, 'wipe denied'); END",
        )

        assertThat(runCatching { TaskDataCleaner(db).clear() }.isFailure).isTrue()
        assertThat(dao.getAllIds()).containsExactly("p1")
        assertThat(db.focusRecordDao().getByTask("p1")).hasSize(1)
    }
}
