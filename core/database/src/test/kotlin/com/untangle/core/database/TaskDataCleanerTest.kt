package com.untangle.core.database

import com.google.common.truth.Truth.assertThat
import com.untangle.core.database.model.CalendarLinkEntity
import com.untangle.core.database.model.EventEntity
import com.untangle.core.database.model.EventSyncStateEntity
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

    @Test
    fun clear_emptiesEventCopySyncStateAndCalendarLink() = runTest {
        val state = EventSyncStateEntity(
            accountName = "me@example.com", accountType = "com.google", calendarId = 7, calendarSyncId = "calendar",
            rangeStartMillis = 0, rangeEndMillis = 1_000, rangeTimeZone = "Asia/Seoul", calendarColor = null, fullHash = 1,
        )
        val event = EventEntity(
            eventId = 1, originalStartMillis = 0, beginMillis = 10, endMillis = 20, isAllDay = false, timeZone = null,
            originalEventId = null, syncId = null, title = "title", location = null,
            description = null, rrule = null, contentHash = 1,
        )
        db.eventDao().replaceAllEvents(listOf(event), state)
        db.openHelper.writableDatabase.execSQL(
            "INSERT INTO calendar_link (id, account_name, account_type, calendar_id) VALUES (0, 'me@example.com', 'com.google', 7)",
        )

        TaskDataCleaner(db).clear()

        assertThat(db.eventDao().getKeysAndContentHashes()).isEmpty()
        assertThat(db.eventDao().getSyncState()).isNull()
        assertThat(db.eventDao().observeCalendarLink().first()).isNull()
    }
}
