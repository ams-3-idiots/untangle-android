package com.untangle.core.database

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.untangle.core.common.time.logicalToday
import com.untangle.core.database.di.buildUntangleDatabase
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.util.TimeZone

/**
 * 두 번째 테스트가 핵심이다 — 포괄적 `fallbackToDestructiveMigration` 이면 Room 이 던지는 대신
 * 조용히 지우므로 그 테스트가 실패한다.
 *
 * Robolectric 4.14.1 은 SDK <= 35 만 지원하는데 `compileSdk` 는 37 이다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DatabaseMigrationPolicyTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    private lateinit var originalTimeZone: TimeZone

    // 알림 이관은 기기 시간대로 날짜·시각을 가른다 — 고정하지 않으면 기대값이 실행 환경을 탄다.
    @Before
    fun pinTimeZone() {
        originalTimeZone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Seoul"))
    }

    @After
    fun tearDown() {
        TimeZone.setDefault(originalTimeZone)
        context.deleteDatabase(DB_NAME)
    }

    @Test
    fun `database left at a pre-release version is recreated rather than refused`() {
        seedDatabase(userVersion = 5)

        val database = buildUntangleDatabase(context, DB_NAME)
        val tasks = try {
            database.openHelper.writableDatabase.queryTaskCount()
        } finally {
            database.close()
        }

        assertThat(tasks).isEqualTo(0)
    }

    @Test
    fun `database left at a shipped version fails loudly instead of dropping rows`() {
        seedDatabase(userVersion = SHIPPED_VERSION_AHEAD_OF_CODE)
        val database = buildUntangleDatabase(context, DB_NAME)

        val failure = assertThrows(IllegalStateException::class.java) {
            database.openHelper.writableDatabase
        }
        database.close()

        assertThat(failure).hasMessageThat().contains("migration")
        assertThat(readSeededRowCount()).isEqualTo(1)
    }

    @Test
    fun `a shipped version 6 database keeps its rows when upgraded`() {
        seedVersion6Database()

        val database = buildUntangleDatabase(context, DB_NAME)
        // 새 컬럼으로 거르는 것이 컬럼 존재까지 함께 단언한다 — 없으면 쿼리가 던진다.
        val survivors = try {
            database.openHelper.writableDatabase
                .query(
                    "SELECT title, focused_seconds, completed_at FROM tasks " +
                        "WHERE remind_at IS NULL AND completed_at IS NULL",
                )
                .use { cursor ->
                    buildList {
                        while (cursor.moveToNext()) {
                            add(Triple(cursor.getString(0), cursor.getInt(1), cursor.isNull(2)))
                        }
                    }
                }
        } finally {
            database.close()
        }

        // 언제 완료했는지 알 수 없는 값을 지어내지 않으므로 기존 행의 완료 시각은 null 로 남는다.
        assertThat(survivors).containsExactly(Triple(SEEDED_TITLE, 0, true))
    }

    @Test
    fun `a shipped version 6 database gains the focus records table when upgraded`() {
        seedVersion6Database()

        val database = buildUntangleDatabase(context, DB_NAME)
        val indices = try {
            database.openHelper.writableDatabase.apply {
                // 마이그레이션 DDL 이 내보낸 스키마와 어긋나면 Room 이 이 시점에 던진다.
                query("SELECT COUNT(*) FROM focus_records").use { it.moveToFirst() }
            }.query("SELECT name FROM sqlite_master WHERE type = 'index' AND tbl_name = 'focus_records'")
                .use { cursor -> buildList { while (cursor.moveToNext()) add(cursor.getString(0)) } }
        } finally {
            database.close()
        }

        assertThat(indices).containsAtLeast(
            "index_focus_records_task_id",
            "index_focus_records_root_task_id",
            "index_focus_records_started_at",
        )
    }

    @Test
    fun `a shipped version 8 database keeps its rows and classifies them as insufficient data`() {
        seedVersion8Database()

        val database = buildUntangleDatabase(context, DB_NAME)
        val classified = try {
            database.openHelper.writableDatabase
                .query(
                    "SELECT tasks.id, task_sync_state.measurement_status, " +
                        "task_sync_state.last_server_revision, task_sync_state.synced_updated_at " +
                        "FROM tasks JOIN task_sync_state ON task_sync_state.task_id = tasks.id",
                )
                .use { cursor ->
                    buildList {
                        while (cursor.moveToNext()) {
                            add(
                                listOf(
                                    cursor.getString(0),
                                    cursor.getString(1),
                                    cursor.isNull(2),
                                    cursor.isNull(3),
                                ),
                            )
                        }
                    }
                }
        } finally {
            database.close()
        }

        // 서버에 한 번도 보내지 않은 행이므로 revision 과 전송 스탬프는 비어 있어야 한다 —
        // 값이 채워지면 그 행이 미전송에서 빠져 영영 올라가지 않는다.
        assertThat(classified).containsExactly(
            listOf("orphan-parent", "INSUFFICIENT_DATA", true, true),
            listOf("orphan-child", "INSUFFICIENT_DATA", true, true),
            listOf("live", "INSUFFICIENT_DATA", true, true),
        )
    }

    @Test
    fun `upgrading from version 8 propagates a deleted parent's tombstone to its children`() {
        seedVersion8Database()

        val database = buildUntangleDatabase(context, DB_NAME)
        val tombstones = try {
            database.openHelper.writableDatabase
                .query("SELECT id, deleted_at, updated_at FROM tasks ORDER BY id")
                .use { cursor ->
                    buildList {
                        while (cursor.moveToNext()) {
                            add(Triple(cursor.getString(0), cursor.getString(1), cursor.getString(2)))
                        }
                    }
                }
        } finally {
            database.close()
        }

        // 자식은 부모와 **같은** 삭제 시각을 받고, `updated_at` 은 그대로다 — 언제 지워졌는지는
        // 부모가 알고, 전송 여부는 비어 있는 synced_updated_at 이 답한다.
        assertThat(tombstones).containsExactly(
            Triple("live", null, SEEDED_AT),
            Triple("orphan-child", DELETED_AT, SEEDED_AT),
            Triple("orphan-parent", DELETED_AT, DELETED_AT),
        )
    }

    @Test
    fun `a shipped version 9 database keeps its focus records and marks none of them uploaded`() {
        seedVersion9Database()

        val database = buildUntangleDatabase(context, DB_NAME)
        val state = try {
            val db = database.openHelper.writableDatabase
            val segments = db.query("SELECT id FROM focus_records").use { cursor ->
                buildList { while (cursor.moveToNext()) add(cursor.getString(0)) }
            }
            val marks = db.query("SELECT COUNT(*) FROM focus_record_upload_state").use { cursor ->
                cursor.moveToFirst()
                cursor.getInt(0)
            }
            segments to marks
        } finally {
            database.close()
        }

        // 마이그레이션이 확인 행을 만들면 기존 구간이 한 번도 올라가지 않은 채 대상에서 빠진다.
        assertThat(state.first).containsExactly("segment")
        assertThat(state.second).isEqualTo(0)
    }

    @Test
    fun `a shipped version 10 database keeps its rows and marks none of them as sample`() {
        seedVersion10Database()

        val database = buildUntangleDatabase(context, DB_NAME)
        val rows = try {
            database.openHelper.writableDatabase
                .query("SELECT id, title, sort_order, created_at, updated_at, is_sample FROM tasks ORDER BY id")
                .use { cursor ->
                    buildList {
                        while (cursor.moveToNext()) {
                            add(
                                listOf(
                                    cursor.getString(0), cursor.getString(1), cursor.getLong(2),
                                    cursor.getString(3), cursor.getString(4), cursor.getInt(5),
                                ),
                            )
                        }
                    }
                }
        } finally {
            database.close()
        }

        assertThat(rows).containsExactly(
            listOf("live", SEEDED_TITLE, 1024L, SEEDED_AT, SEEDED_AT, 0),
            listOf("other", "another task", 2048L, SEEDED_AT, SEEDED_AT, 0),
        ).inOrder()
    }

    @Test
    fun `a shipped version 11 database gets a null planned_time on every row and keeps its due columns`() {
        seedVersion11Database()

        val database = buildUntangleDatabase(context, DB_NAME)
        val (plannedTimes, dueColumns) = try {
            val db = database.openHelper.writableDatabase
            Pair(
                db.query("SELECT planned_time FROM tasks").use { cursor ->
                    buildList { while (cursor.moveToNext()) add(cursor.getString(0)) }
                },
                db.query("SELECT due_date, due_time, reminder_minutes_before FROM tasks WHERE id = 'live'")
                    .use { cursor ->
                        cursor.moveToFirst()
                        listOf(cursor.getString(0), cursor.getString(1), cursor.getInt(2))
                    },
            )
        } finally {
            database.close()
        }

        assertThat(plannedTimes).hasSize(5)
        assertThat(plannedTimes.filterNotNull()).isEmpty()
        assertThat(dueColumns).containsExactly("2026-06-01", "09:00", 30).inOrder()
    }

    @Test
    fun `a shipped version 11 database gets its archived parents back as active without touching their day`() {
        seedVersion11ArchivedDatabase()

        val revived = migrateAndReadTasks().getValue("revived")

        assertThat(revived.status).isEqualTo("active")
        assertThat(revived.completedAt).isNull()
        assertThat(revived.updatedAt).isGreaterThan(SEEDED_AT)
        assertThat(revived.updatedAt).matches("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}\\.\\d{3}Z")
        assertThat(revived.plannedFor).isEqualTo(PLANNED_FOR)
        assertThat(revived.editedAt).isEqualTo(EDITED_AT)
    }

    @Test
    fun `the version 12 migration leaves deleted, child, active and done rows alone`() {
        seedVersion11ArchivedDatabase()
        val untouched = mapOf(
            "archived-deleted" to "archived",
            "archived-child" to "archived",
            "revived-child" to "done",
            "active-parent" to "active",
            "done-parent" to "done",
        )
        val before = readSeededTasks().filterKeys(untouched::containsKey)

        val after = migrateAndReadTasks().filterKeys(untouched::containsKey)

        assertThat(after.mapValues { it.value.status }).isEqualTo(untouched)
        assertThat(after).isEqualTo(before)
    }

    @Test
    fun `the version 12 migration keeps the sync state rows and queues only the revived parent for upload`() = runTest {
        seedVersion11ArchivedDatabase()
        val database = buildUntangleDatabase(context, DB_NAME)

        val (syncedStamps, pendingIds) = try {
            val stamps = database.openHelper.writableDatabase
                .query("SELECT task_id, synced_updated_at FROM task_sync_state")
                .use { cursor ->
                    buildMap { while (cursor.moveToNext()) put(cursor.getString(0), cursor.getString(1)) }
                }
            Pair(stamps, database.taskDao().getPendingSync(limit = -1).map { it.id })
        } finally {
            database.close()
        }

        assertThat(syncedStamps).isEqualTo(ARCHIVED_SEED_TASK_IDS.associateWith { SEEDED_AT })
        assertThat(pendingIds).containsExactly("revived")
    }

    @Test
    fun `the version 12 migration moves a reminder on an undated task to that day at the reminder time`() {
        seedVersion11ReminderDatabase()

        val moved = migrateAndReadPlannedRows().getValue("undated")

        assertThat(moved.plannedFor).isEqualTo("2026-10-05")
        assertThat(moved.plannedTime).isEqualTo("15:00")
    }

    @Test
    fun `the version 12 migration overwrites the day of a task planned for another day with the reminder's day`() {
        seedVersion11ReminderDatabase()

        val moved = migrateAndReadPlannedRows().getValue("other-day")

        assertThat(moved.plannedFor).isEqualTo("2026-10-05")
        assertThat(moved.plannedTime).isEqualTo("01:00")
    }

    @Test
    fun `the version 12 migration drops the seconds of a reminder`() {
        seedVersion11ReminderDatabase()

        val moved = migrateAndReadPlannedRows().getValue("with-seconds")

        assertThat(moved.plannedTime).isEqualTo("15:00")
    }

    @Test
    fun `the version 12 migration moves reminders of done, formerly archived and past tasks too`() {
        seedVersion11ReminderDatabase()

        val rows = migrateAndReadPlannedRows()

        assertThat(rows.getValue("done-past").let { it.plannedFor to it.plannedTime })
            .isEqualTo("2026-06-01" to "09:30")
        assertThat(rows.getValue("archived-past").let { it.plannedFor to it.plannedTime })
            .isEqualTo("2026-06-01" to "08:30")
    }

    @Test
    fun `the version 12 migration leaves deleted, child and reminderless rows as they were`() {
        seedVersion11ReminderDatabase()

        val rows = migrateAndReadPlannedRows()

        listOf("deleted", "child", "no-reminder").forEach { id ->
            val seed = REMINDER_SEEDS.getValue(id)
            assertThat(rows.getValue(id))
                .isEqualTo(PlannedRow(seed.plannedFor, null, seed.remindAt, SEEDED_AT))
        }
    }

    @Test
    fun `the version 12 migration queues exactly the moved reminders for upload`() = runTest {
        seedVersion11ReminderDatabase()
        val database = buildUntangleDatabase(context, DB_NAME)

        val (rows, pendingIds) = try {
            Pair(
                database.openHelper.writableDatabase.query(PLANNED_ROWS_SQL).use { it.toPlannedRows() },
                database.taskDao().getPendingSync(limit = -1).map { it.id },
            )
        } finally {
            database.close()
        }

        assertThat(pendingIds).containsExactlyElementsIn(MOVED_REMINDER_IDS)
        MOVED_REMINDER_IDS.forEach { id -> assertThat(rows.getValue(id).updatedAt).isGreaterThan(SEEDED_AT) }
    }

    @Test
    fun `the version 12 migration never leaves a planned_time without a planned_for`() {
        seedVersion11ReminderDatabase()

        val rows = migrateAndReadPlannedRows()

        assertThat(rows.filterValues { it.plannedTime != null && it.plannedFor == null }).isEmpty()
    }

    @Test
    fun `the version 12 migration keeps remind_at as it was on every row`() {
        seedVersion11ReminderDatabase()

        val rows = migrateAndReadPlannedRows()

        assertThat(rows.mapValues { it.value.remindAt })
            .isEqualTo(REMINDER_SEEDS.mapValues { it.value.remindAt })
    }

    @Test
    fun `the version 12 migration skips an unreadable remind_at without failing the upgrade`() {
        seedVersion11ReminderDatabase()

        val unreadable = migrateAndReadPlannedRows().getValue("unreadable")

        assertThat(unreadable).isEqualTo(PlannedRow("2026-06-01", null, "not-a-timestamp", SEEDED_AT))
    }

    @Test
    fun `the version 12 migration moves today's active parents without a time or reminder to undated, samples included`() {
        seedVersion11TodayDatabase()

        val rows = migrateAndReadTodayRows()

        MOVED_TODAY_IDS.forEach { id ->
            assertThat(rows.getValue(id).plannedFor).isNull()
            assertThat(rows.getValue(id).updatedAt).isGreaterThan(SEEDED_AT)
        }
    }

    @Test
    fun `the version 12 migration leaves today's done, deleted and child rows and other days' rows as they were`() {
        val seeds = seedVersion11TodayDatabase()

        val rows = migrateAndReadTodayRows()

        listOf("today-done", "yesterday", "tomorrow", "today-deleted", "today-child").forEach { id ->
            assertThat(rows.getValue(id)).isEqualTo(seeds.getValue(id).toRow(id))
        }
    }

    @Test
    fun `the version 12 migration keeps today on a task it revives from the archive`() {
        val seeds = seedVersion11TodayDatabase()

        val revived = migrateAndReadTodayRows().getValue("today-archived")

        assertThat(revived.status).isEqualTo("active")
        assertThat(revived.plannedFor).isEqualTo(seeds.getValue("today-archived").plannedFor)
    }

    @Test
    fun `the version 12 migration keeps today on a task with a reminder and gives it the reminder's time`() {
        val seeds = seedVersion11TodayDatabase()

        val moved = migrateAndReadTodayRows().getValue("remind-today")

        assertThat(moved.plannedFor).isEqualTo(seeds.getValue("remind-today").plannedFor)
        assertThat(moved.plannedTime).isEqualTo("15:00")
    }

    @Test
    fun `the version 12 migration gives a today task whose reminder is on another day the reminder's day and time`() {
        val seeds = seedVersion11TodayDatabase()

        val moved = migrateAndReadTodayRows().getValue("remind-other-day")

        assertThat(moved.plannedFor).isEqualTo(seeds.getValue("tomorrow").plannedFor)
        assertThat(moved.plannedTime).isEqualTo("15:00")
    }

    @Test
    fun `the version 12 migration keeps today and no time on a task whose remind_at it cannot read`() {
        val seeds = seedVersion11TodayDatabase()

        val unreadable = migrateAndReadTodayRows().getValue("remind-unreadable")

        assertThat(unreadable).isEqualTo(seeds.getValue("remind-unreadable").toRow("remind-unreadable"))
    }

    @Test
    fun `the version 12 migration never leaves a planned_time without a planned_for when it moves today's tasks`() {
        seedVersion11TodayDatabase()

        val rows = migrateAndReadTodayRows()

        assertThat(rows.filterValues { it.plannedTime != null && it.plannedFor == null }).isEmpty()
    }

    @Test
    fun `the version 12 migration queues the moved, reminded and revived today tasks for upload but not a sample`() = runTest {
        seedVersion11TodayDatabase()
        val database = buildUntangleDatabase(context, DB_NAME)

        val pendingIds = try {
            database.taskDao().getPendingSync(limit = -1).map { it.id }
        } finally {
            database.close()
        }

        assertThat(pendingIds)
            .containsExactly("today-plain", "remind-today", "remind-other-day", "today-archived")
    }

    @Test
    fun `a version 12 database opened again does not move a today task added after the upgrade`() {
        val today = seedVersion11TodayDatabase().getValue("today-plain").plannedFor
        migrateAndReadTodayRows()
        SQLiteDatabase.openDatabase(
            context.getDatabasePath(DB_NAME).path,
            null,
            SQLiteDatabase.OPEN_READWRITE,
        ).use { db ->
            db.execSQL(
                """
                INSERT INTO tasks (id, title, sort_order, created_at, updated_at, planned_for)
                VALUES ('added-later', 'added after the upgrade', 1024, ?, ?, ?)
                """,
                arrayOf(SEEDED_AT, SEEDED_AT, today),
            )
            db.execSQL(
                """
                INSERT INTO task_sync_state (task_id, measurement_status, synced_updated_at)
                VALUES ('added-later', 'INSUFFICIENT_DATA', ?)
                """,
                arrayOf(SEEDED_AT),
            )
        }

        val added = migrateAndReadTodayRows().getValue("added-later")

        assertThat(added.plannedFor).isEqualTo(today)
        assertThat(added.updatedAt).isEqualTo(SEEDED_AT)
    }

    @Test
    fun `the version 12 migration changes only planned_for and updated_at on a moved today task`() {
        val seeds = seedVersion11TodayDatabase()

        val rows = migrateAndReadTodayRows()

        MOVED_TODAY_IDS.forEach { id ->
            val seed = seeds.getValue(id)
            assertThat(rows.getValue(id).copy(plannedFor = seed.plannedFor, updatedAt = SEEDED_AT))
                .isEqualTo(seed.toRow(id))
        }
    }

    @Test
    fun `a shipped version 12 database keeps its rows and gains an empty task_drop_state`() {
        seedVersion12Database()
        val before = readSeededTasks()

        val database = buildUntangleDatabase(context, DB_NAME)
        val (after, dropStateRows) = try {
            val db = database.openHelper.writableDatabase
            Pair(
                db.query(TASK_ROWS_SQL).use { it.toTaskRows() },
                db.query("SELECT COUNT(*) FROM task_drop_state").use { cursor ->
                    cursor.moveToFirst()
                    cursor.getInt(0)
                },
            )
        } finally {
            database.close()
        }

        assertThat(before.keys).containsExactly("parent", "done-parent", "child", "deleted")
        assertThat(after).isEqualTo(before)
        assertThat(dropStateRows).isEqualTo(0)
    }

    @Test
    fun `a shipped version 13 database keeps its rows and swaps the tasks indexes`() {
        seedVersion12Database(ddl = VERSION_13_DDL, version = 13)
        val before = readSeededTasks()

        val database = buildUntangleDatabase(context, DB_NAME)
        val (after, indexes) = try {
            val db = database.openHelper.writableDatabase
            Pair(
                db.query(TASK_ROWS_SQL).use { it.toTaskRows() },
                db.query("SELECT name FROM sqlite_master WHERE type = 'index' AND tbl_name = 'tasks'")
                    .use { cursor -> buildList { while (cursor.moveToNext()) add(cursor.getString(0)) } }
                    .filterNot { it.startsWith("sqlite_autoindex") },
            )
        } finally {
            database.close()
        }

        assertThat(after).isEqualTo(before)
        assertThat(indexes).containsExactly(
            "index_tasks_parent_id_sort_order",
            "index_tasks_parent_id_planned_for",
        )
    }

    @Test
    fun `a shipped version 14 database keeps its rows and gains empty engagement tables`() {
        seedVersion12Database(ddl = VERSION_14_DDL, version = 14)
        val before = readSeededTasks()

        val database = buildUntangleDatabase(context, DB_NAME)
        val (after, engagementRows) = try {
            val db = database.openHelper.writableDatabase
            Pair(
                db.query(TASK_ROWS_SQL).use { it.toTaskRows() },
                listOf("engagement_events", "engagement_cursor", "engagement_activity").sumOf { table ->
                    db.query("SELECT COUNT(*) FROM $table").use { cursor ->
                        cursor.moveToFirst()
                        cursor.getInt(0)
                    }
                },
            )
        } finally {
            database.close()
        }

        assertThat(after).isEqualTo(before)
        assertThat(engagementRows).isEqualTo(0)
    }

    @Test
    fun `a shipped version 15 database keeps its rows and gains empty event and calendar link tables`() {
        seedVersion12Database(ddl = VERSION_15_DDL, version = 15)
        val before = readSeededTasks()

        val database = buildUntangleDatabase(context, DB_NAME)
        val (after, eventRows) = try {
            val db = database.openHelper.writableDatabase
            Pair(
                db.query(TASK_ROWS_SQL).use { it.toTaskRows() },
                listOf("event", "event_sync_state", "calendar_link").sumOf { table ->
                    db.query("SELECT COUNT(*) FROM $table").use { cursor ->
                        cursor.moveToFirst()
                        cursor.getInt(0)
                    }
                },
            )
        } finally {
            database.close()
        }

        assertThat(after).isEqualTo(before)
        assertThat(eventRows).isEqualTo(0)
    }

    @Test
    fun `a version 16 database keeps its event rows as linked rows and its link as read-only when upgraded`() {
        seedVersion12Database(ddl = VERSION_16_DDL, version = 16)
        SQLiteDatabase.openDatabase(context.getDatabasePath(DB_NAME).path, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
            db.execSQL(
                "INSERT INTO event (event_id, calendar_id, original_start_millis, begin_millis, end_millis, is_all_day, " +
                    "content_hash) VALUES (7, 1, 0, 100, 200, 0, 42)",
            )
            db.execSQL(
                "INSERT INTO calendar_link (id, account_name, account_type, calendar_id) VALUES (0, 'me', 'com.google', 1)",
            )
        }
        val before = readSeededTasks()

        val database = buildUntangleDatabase(context, DB_NAME)
        val (after, event, isWritable) = try {
            val db = database.openHelper.writableDatabase
            Triple(
                db.query(TASK_ROWS_SQL).use { it.toTaskRows() },
                db.query("SELECT event_id, is_retained, retained_color FROM event").use { cursor ->
                    cursor.moveToFirst()
                    Triple(cursor.getLong(0), cursor.getInt(1), cursor.isNull(2))
                },
                db.query("SELECT is_writable FROM calendar_link").use { cursor ->
                    cursor.moveToFirst()
                    cursor.getInt(0)
                },
            )
        } finally {
            database.close()
        }

        assertThat(after).isEqualTo(before)
        assertThat(event).isEqualTo(Triple(7L, 0, true))
        assertThat(isWritable).isEqualTo(0)
    }

    // 테이블이 스키마까지 정확할 필요는 없다 — Room 은 스키마를 검증하기 **전에** 버전만 보고 판단한다.
    private fun seedDatabase(userVersion: Int) {
        val file = context.getDatabasePath(DB_NAME)
        file.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            db.execSQL("CREATE TABLE tasks (id TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL)")
            db.execSQL("INSERT INTO tasks (id, title) VALUES ('seeded', '$SEEDED_TITLE')")
            db.version = userVersion
        }
    }

    private fun seedVersion6Database() {
        val file = context.getDatabasePath(DB_NAME)
        file.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            VERSION_6_DDL.forEach(db::execSQL)
            db.execSQL(
                """
                INSERT INTO tasks (id, title, sort_order, created_at, updated_at)
                VALUES ('seeded', '$SEEDED_TITLE', 1024, '$SEEDED_AT', '$SEEDED_AT')
                """,
            )
            db.version = 6
        }
    }

    /** 부모만 지워진 채 자식이 살아 있는 상태 — 이 결함이 version 9 마이그레이션의 대상이다. */
    private fun seedVersion8Database() {
        val file = context.getDatabasePath(DB_NAME)
        file.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            VERSION_8_DDL.forEach(db::execSQL)
            db.execSQL(
                """
                INSERT INTO tasks (id, title, sort_order, created_at, updated_at, deleted_at)
                VALUES ('orphan-parent', 'deleted parent', 1024, '$SEEDED_AT', '$DELETED_AT', '$DELETED_AT')
                """,
            )
            db.execSQL(
                """
                INSERT INTO tasks (id, title, parent_id, sort_order, created_at, updated_at)
                VALUES ('orphan-child', 'surviving child', 'orphan-parent', 1024, '$SEEDED_AT', '$SEEDED_AT')
                """,
            )
            db.execSQL(
                """
                INSERT INTO tasks (id, title, sort_order, created_at, updated_at)
                VALUES ('live', '$SEEDED_TITLE', 2048, '$SEEDED_AT', '$SEEDED_AT')
                """,
            )
            db.version = 8
        }
    }

    /** version 9 = version 8 스키마 + `task_sync_state`. 구간 하나를 심어 두고 올린다. */
    private fun seedVersion9Database() {
        val file = context.getDatabasePath(DB_NAME)
        file.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            (VERSION_8_DDL + TASK_SYNC_STATE_DDL).forEach(db::execSQL)
            db.execSQL(
                """
                INSERT INTO tasks (id, title, sort_order, created_at, updated_at)
                VALUES ('live', '$SEEDED_TITLE', 1024, '$SEEDED_AT', '$SEEDED_AT')
                """,
            )
            db.execSQL(
                """
                INSERT INTO focus_records
                    (id, task_id, root_task_id, started_at, ended_at, seconds, mode, session_id, created_at)
                VALUES ('segment', 'live', 'live', '$SEEDED_AT', '$SEEDED_AT', 540, 'stopwatch', 'sess', '$SEEDED_AT')
                """,
            )
            db.version = 9
        }
    }

    /** version 10 스키마 — `tasks`에 `is_sample`이 아직 없다. */
    private fun seedVersion10Database() {
        val file = context.getDatabasePath(DB_NAME)
        file.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            (VERSION_8_DDL + TASK_SYNC_STATE_DDL + FOCUS_RECORD_UPLOAD_STATE_DDL).forEach(db::execSQL)
            db.execSQL(
                """
                INSERT INTO tasks (id, title, sort_order, created_at, updated_at)
                VALUES ('live', '$SEEDED_TITLE', 1024, '$SEEDED_AT', '$SEEDED_AT'),
                       ('other', 'another task', 2048, '$SEEDED_AT', '$SEEDED_AT')
                """,
            )
            db.version = 10
        }
    }

    /** version 11 스키마 — `planned_time`이 아직 없다. */
    private fun seedVersion11Database() {
        val file = context.getDatabasePath(DB_NAME)
        file.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            VERSION_11_DDL.forEach(db::execSQL)
            db.execSQL(
                """
                INSERT INTO tasks
                    (id, title, parent_id, sort_order, created_at, updated_at, deleted_at, is_sample,
                     due_date, due_time, reminder_minutes_before, planned_for)
                VALUES ('live', '$SEEDED_TITLE', NULL, 1024, '$SEEDED_AT', '$SEEDED_AT', NULL, 0,
                        '2026-06-01', '09:00', 30, '2026-06-01'),
                       ('child', 'a subtask', 'live', 1024, '$SEEDED_AT', '$SEEDED_AT', NULL, 0,
                        NULL, NULL, NULL, '2026-06-01'),
                       ('deleted', 'a deleted task', NULL, 2048, '$SEEDED_AT', '$DELETED_AT', '$DELETED_AT', 0,
                        NULL, NULL, NULL, NULL),
                       ('sample', 'a sample task', NULL, 3072, '$SEEDED_AT', '$SEEDED_AT', NULL, 1,
                        NULL, NULL, NULL, '2026-06-01'),
                       ('sample-child', 'a sample subtask', 'sample', 1024, '$SEEDED_AT', '$SEEDED_AT', NULL, 1,
                        NULL, NULL, NULL, '2026-06-01')
                """,
            )
            db.version = 11
        }
    }

    private fun seedVersion11ArchivedDatabase() {
        val file = context.getDatabasePath(DB_NAME)
        file.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            VERSION_11_DDL.forEach(db::execSQL)
            db.execSQL(
                """
                INSERT INTO tasks
                    (id, title, parent_id, status, sort_order, created_at, updated_at, deleted_at,
                     completed_at, planned_for, remind_at, edited_at)
                VALUES ('revived', 'an archived parent', NULL, 'archived', 1024, '$SEEDED_AT', '$SEEDED_AT', NULL,
                        '$COMPLETED_AT', '$PLANNED_FOR', NULL, '$EDITED_AT'),
                       ('archived-deleted', 'a deleted archived parent', NULL, 'archived', 2048, '$SEEDED_AT',
                        '$SEEDED_AT', '$DELETED_AT', '$COMPLETED_AT', '$PLANNED_FOR', '$REMIND_AT',
                        '$EDITED_AT'),
                       ('active-parent', 'an active parent', NULL, 'active', 3072, '$SEEDED_AT', '$SEEDED_AT', NULL,
                        NULL, '$PLANNED_FOR', NULL, '$EDITED_AT'),
                       ('archived-child', 'an archived subtask', 'active-parent', 'archived', 1024, '$SEEDED_AT',
                        '$SEEDED_AT', NULL, '$COMPLETED_AT', '$PLANNED_FOR', '$REMIND_AT',
                        '$EDITED_AT'),
                       ('done-parent', 'a done parent', NULL, 'done', 4096, '$SEEDED_AT', '$SEEDED_AT', NULL,
                        '$COMPLETED_AT', '$PLANNED_FOR', NULL, '$EDITED_AT'),
                       ('revived-child', 'a done subtask of the revived parent', 'revived', 'done', 1024,
                        '$SEEDED_AT', '$SEEDED_AT', NULL, '$COMPLETED_AT', '$PLANNED_FOR', NULL, NULL)
                """,
            )
            ARCHIVED_SEED_TASK_IDS.forEach { id ->
                db.execSQL(
                    """
                    INSERT INTO task_sync_state (task_id, measurement_status, synced_updated_at)
                    VALUES ('$id', 'INSUFFICIENT_DATA', '$SEEDED_AT')
                    """,
                )
            }
            db.version = 11
        }
    }

    private fun seedVersion11ReminderDatabase() {
        val file = context.getDatabasePath(DB_NAME)
        file.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            VERSION_11_DDL.forEach(db::execSQL)
            REMINDER_SEEDS.entries.forEachIndexed { index, (id, seed) ->
                db.execSQL(
                    """
                    INSERT INTO tasks
                        (id, title, parent_id, status, sort_order, created_at, updated_at, deleted_at,
                         planned_for, remind_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """,
                    arrayOf<Any?>(
                        id, "task $id", seed.parentId, seed.status, 1024L * (index + 1), SEEDED_AT, SEEDED_AT,
                        seed.deletedAt, seed.plannedFor, seed.remindAt,
                    ),
                )
                db.execSQL(
                    """
                    INSERT INTO task_sync_state (task_id, measurement_status, synced_updated_at)
                    VALUES (?, 'INSUFFICIENT_DATA', ?)
                    """,
                    arrayOf(id, SEEDED_AT),
                )
            }
            db.version = 11
        }
    }

    private fun seedVersion11TodayDatabase(): Map<String, TodaySeed> {
        val seeds = todaySeeds(logicalToday())
        val file = context.getDatabasePath(DB_NAME)
        file.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            VERSION_11_DDL.forEach(db::execSQL)
            seeds.entries.forEachIndexed { index, (id, seed) ->
                val row = seed.toRow(id)
                db.execSQL(
                    """
                    INSERT INTO tasks
                        (id, title, memo, parent_id, status, sort_order, created_at, updated_at, deleted_at,
                         completed_at, planned_for, remind_at, edited_at, is_sample)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """,
                    arrayOf<Any?>(
                        id, row.title, row.memo, seed.parentId, row.status, 1024L * (index + 1), SEEDED_AT,
                        row.updatedAt, seed.deletedAt, row.completedAt, row.plannedFor, row.remindAt, row.editedAt,
                        row.isSample,
                    ),
                )
                db.execSQL(
                    """
                    INSERT INTO task_sync_state (task_id, measurement_status, synced_updated_at)
                    VALUES (?, 'INSUFFICIENT_DATA', ?)
                    """,
                    arrayOf(id, SEEDED_AT),
                )
            }
            db.version = 11
        }
        return seeds
    }

    // `remind_at` 의 06:00Z 는 Asia/Seoul 15:00 이라 같은 날짜에 떨어진다.
    private fun todaySeeds(today: LocalDate): Map<String, TodaySeed> {
        val todayKey = today.toString()
        return linkedMapOf(
            "today-plain" to TodaySeed(plannedFor = todayKey),
            "today-sample" to TodaySeed(plannedFor = todayKey, isSample = true),
            "today-done" to TodaySeed(plannedFor = todayKey, status = "done", completedAt = COMPLETED_AT),
            "yesterday" to TodaySeed(plannedFor = today.minusDays(1).toString()),
            "tomorrow" to TodaySeed(plannedFor = today.plusDays(1).toString()),
            "today-archived" to TodaySeed(plannedFor = todayKey, status = "archived", completedAt = COMPLETED_AT),
            "today-deleted" to TodaySeed(plannedFor = todayKey, deletedAt = DELETED_AT),
            "today-child" to TodaySeed(plannedFor = todayKey, parentId = "today-plain"),
            "remind-today" to TodaySeed(plannedFor = todayKey, remindAt = "${todayKey}T06:00:00.000Z"),
            "remind-other-day" to
                TodaySeed(plannedFor = todayKey, remindAt = "${today.plusDays(1)}T06:00:00.000Z"),
            "remind-unreadable" to TodaySeed(plannedFor = todayKey, remindAt = "not-a-timestamp"),
        )
    }

    private fun TodaySeed.toRow(id: String) = TodayRow(
        title = "task $id",
        memo = "memo of $id",
        status = status,
        plannedFor = plannedFor,
        plannedTime = null,
        remindAt = remindAt,
        editedAt = EDITED_AT,
        completedAt = completedAt,
        isSample = if (isSample) 1 else 0,
        updatedAt = SEEDED_AT,
    )

    private fun migrateAndReadTodayRows(): Map<String, TodayRow> {
        val database = buildUntangleDatabase(context, DB_NAME)
        return try {
            database.openHelper.writableDatabase.query(TODAY_ROWS_SQL).use { it.toTodayRows() }
        } finally {
            database.close()
        }
    }

    private fun seedVersion12Database(ddl: List<String> = VERSION_12_DDL, version: Int = 12) {
        val file = context.getDatabasePath(DB_NAME)
        file.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            ddl.forEach(db::execSQL)
            db.execSQL(
                """
                INSERT INTO tasks
                    (id, title, parent_id, status, sort_order, created_at, updated_at, deleted_at,
                     completed_at, planned_for, planned_time, remind_at, edited_at)
                VALUES ('parent', 'an active parent', NULL, 'active', 1024, '$SEEDED_AT', '$SEEDED_AT', NULL,
                        NULL, '$PLANNED_FOR', '09:00', '$REMIND_AT', '$EDITED_AT'),
                       ('done-parent', 'a done parent', NULL, 'done', 2048, '$SEEDED_AT', '$SEEDED_AT', NULL,
                        '$COMPLETED_AT', '$PLANNED_FOR', NULL, NULL, NULL),
                       ('child', 'a subtask', 'parent', 'active', 1024, '$SEEDED_AT', '$SEEDED_AT', NULL,
                        NULL, '$PLANNED_FOR', NULL, NULL, NULL),
                       ('deleted', 'a deleted task', NULL, 'active', 3072, '$SEEDED_AT', '$DELETED_AT', '$DELETED_AT',
                        NULL, NULL, NULL, NULL, NULL)
                """,
            )
            db.version = version
        }
    }

    private fun readSeededTasks(): Map<String, TaskRow> =
        SQLiteDatabase.openDatabase(
            context.getDatabasePath(DB_NAME).path,
            null,
            SQLiteDatabase.OPEN_READONLY,
        ).use { db -> db.rawQuery(TASK_ROWS_SQL, null).use { it.toTaskRows() } }

    private fun migrateAndReadTasks(): Map<String, TaskRow> {
        val database = buildUntangleDatabase(context, DB_NAME)
        return try {
            database.openHelper.writableDatabase.query(TASK_ROWS_SQL).use { it.toTaskRows() }
        } finally {
            database.close()
        }
    }

    // `TASK_ROWS_SQL` 은 version 11 읽기에도 쓰여 `planned_time` 을 더할 수 없다.
    private fun migrateAndReadPlannedRows(): Map<String, PlannedRow> {
        val database = buildUntangleDatabase(context, DB_NAME)
        return try {
            database.openHelper.writableDatabase.query(PLANNED_ROWS_SQL).use { it.toPlannedRows() }
        } finally {
            database.close()
        }
    }

    private fun readSeededRowCount(): Int =
        SQLiteDatabase.openDatabase(
            context.getDatabasePath(DB_NAME).path,
            null,
            SQLiteDatabase.OPEN_READONLY,
        ).use { db -> db.queryTaskCount() }

    private companion object {
        const val DB_NAME = "migration-policy-test.db"
        const val SEEDED_TITLE = "a task the user typed"
        const val SEEDED_AT = "2026-01-01T00:00:00.000Z"
        const val DELETED_AT = "2026-02-02T02:02:02.000Z"
        const val COMPLETED_AT = "2026-01-03T00:00:00.000Z"
        const val EDITED_AT = "2026-01-02T00:00:00.000Z"
        const val REMIND_AT = "2026-06-01T00:30:00.000Z"
        const val PLANNED_FOR = "2026-06-01"
        val ARCHIVED_SEED_TASK_IDS =
            listOf("revived", "archived-deleted", "active-parent", "archived-child", "done-parent", "revived-child")
        const val TASK_ROWS_SQL =
            "SELECT id, status, completed_at, updated_at, planned_for, remind_at, edited_at FROM tasks"
        const val PLANNED_ROWS_SQL = "SELECT id, planned_for, planned_time, remind_at, updated_at FROM tasks"

        val REMINDER_SEEDS = linkedMapOf(
            "undated" to ReminderSeed(plannedFor = null, remindAt = "2026-10-05T06:00:00.000Z"),
            "other-day" to ReminderSeed(plannedFor = "2026-10-04", remindAt = "2026-10-04T16:00:00.000Z"),
            "with-seconds" to ReminderSeed(plannedFor = null, remindAt = "2026-10-05T06:00:30.000Z"),
            "done-past" to ReminderSeed(
                plannedFor = null,
                remindAt = "2026-06-01T00:30:00.000Z",
                status = "done",
            ),
            "archived-past" to ReminderSeed(
                plannedFor = null,
                remindAt = "2026-05-31T23:30:00.000Z",
                status = "archived",
            ),
            "deleted" to ReminderSeed(plannedFor = null, remindAt = "2026-10-05T06:00:00.000Z", deletedAt = DELETED_AT),
            "child" to ReminderSeed(plannedFor = null, remindAt = "2026-10-05T06:00:00.000Z", parentId = "undated"),
            "no-reminder" to ReminderSeed(plannedFor = "2026-06-01", remindAt = null),
            "unreadable" to ReminderSeed(plannedFor = "2026-06-01", remindAt = "not-a-timestamp"),
        )
        val MOVED_REMINDER_IDS = listOf("undated", "other-day", "with-seconds", "done-past", "archived-past")
        val MOVED_TODAY_IDS = listOf("today-plain", "today-sample")
        const val TODAY_ROWS_SQL =
            "SELECT id, title, memo, status, planned_for, planned_time, remind_at, edited_at, completed_at, " +
                "is_sample, updated_at FROM tasks"

        // dev-stage 허용 목록 밖이면서 **코드 version 보다 앞선** 버전이어야 한다. 코드가 클래스를
        // 갖지 않는 버전으로의 업그레이드는 직접 몰 수 없어 반대 방향에서 같은 "마이그레이션 없음"
        // 판정을 태우는데, 코드 version 과 같아지면 Room 이 아무 판정도 하지 않아 vacuous 해진다.
        const val SHIPPED_VERSION_AHEAD_OF_CODE = 18

        // `schemas/com.untangle.core.database.UntangleDatabase/6.json` 의 createSql 그대로. Room 은
        // 마이그레이션 직후 스키마를 검증하므로 근사치 테이블로는 통과하지 못한다.
        val VERSION_6_DDL = listOf(
            "CREATE TABLE IF NOT EXISTS `tasks` (`id` TEXT NOT NULL, `title` TEXT NOT NULL, " +
                "`memo` TEXT, `importance` INTEGER, `estimated_minutes` INTEGER, `due_date` TEXT, " +
                "`due_time` TEXT, `reminder_minutes_before` INTEGER, `planned_for` TEXT, " +
                "`source_excerpt` TEXT, `status` TEXT NOT NULL DEFAULT 'active', `parent_id` TEXT, " +
                "`sort_order` INTEGER NOT NULL, `source_session_id` TEXT, `edited_at` TEXT, " +
                "`created_at` TEXT NOT NULL, `updated_at` TEXT NOT NULL, `deleted_at` TEXT, " +
                "PRIMARY KEY(`id`), FOREIGN KEY(`parent_id`) REFERENCES `tasks`(`id`) " +
                "ON UPDATE NO ACTION ON DELETE NO ACTION )",
            "CREATE INDEX IF NOT EXISTS `index_tasks_parent_id` ON `tasks` (`parent_id`)",
            "CREATE INDEX IF NOT EXISTS `index_tasks_status` ON `tasks` (`status`)",
            "CREATE INDEX IF NOT EXISTS `index_tasks_planned_for` ON `tasks` (`planned_for`)",
        )

        // `schemas/com.untangle.core.database.UntangleDatabase/8.json` 의 createSql 그대로.
        val VERSION_8_DDL = listOf(
            "CREATE TABLE IF NOT EXISTS `tasks` (`id` TEXT NOT NULL, `title` TEXT NOT NULL, " +
                "`memo` TEXT, `importance` INTEGER, `estimated_minutes` INTEGER, `due_date` TEXT, " +
                "`due_time` TEXT, `reminder_minutes_before` INTEGER, `planned_for` TEXT, " +
                "`source_excerpt` TEXT, `status` TEXT NOT NULL DEFAULT 'active', `parent_id` TEXT, " +
                "`sort_order` INTEGER NOT NULL, `source_session_id` TEXT, `edited_at` TEXT, " +
                "`created_at` TEXT NOT NULL, `updated_at` TEXT NOT NULL, `deleted_at` TEXT, " +
                "`remind_at` TEXT, `focused_seconds` INTEGER NOT NULL DEFAULT 0, " +
                "`completed_at` TEXT, PRIMARY KEY(`id`), FOREIGN KEY(`parent_id`) " +
                "REFERENCES `tasks`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION )",
            "CREATE INDEX IF NOT EXISTS `index_tasks_parent_id` ON `tasks` (`parent_id`)",
            "CREATE INDEX IF NOT EXISTS `index_tasks_status` ON `tasks` (`status`)",
            "CREATE INDEX IF NOT EXISTS `index_tasks_planned_for` ON `tasks` (`planned_for`)",
            "CREATE TABLE IF NOT EXISTS `focus_records` (`id` TEXT NOT NULL, " +
                "`task_id` TEXT NOT NULL, `root_task_id` TEXT NOT NULL, " +
                "`started_at` TEXT NOT NULL, `ended_at` TEXT NOT NULL, " +
                "`seconds` INTEGER NOT NULL, `mode` TEXT NOT NULL, " +
                "`session_id` TEXT NOT NULL, `created_at` TEXT NOT NULL, " +
                "PRIMARY KEY(`id`))",
            "CREATE INDEX IF NOT EXISTS `index_focus_records_task_id` ON `focus_records` (`task_id`)",
            "CREATE INDEX IF NOT EXISTS `index_focus_records_root_task_id` ON `focus_records` (`root_task_id`)",
            "CREATE INDEX IF NOT EXISTS `index_focus_records_started_at` ON `focus_records` (`started_at`)",
        )

        // `schemas/com.untangle.core.database.UntangleDatabase/9.json` 의 createSql 그대로.
        val TASK_SYNC_STATE_DDL = listOf(
            "CREATE TABLE IF NOT EXISTS `task_sync_state` (`task_id` TEXT NOT NULL, " +
                "`measurement_status` TEXT NOT NULL, `last_server_revision` INTEGER, " +
                "`synced_updated_at` TEXT, PRIMARY KEY(`task_id`), " +
                "FOREIGN KEY(`task_id`) REFERENCES `tasks`(`id`) " +
                "ON UPDATE NO ACTION ON DELETE CASCADE )",
        )

        // `schemas/com.untangle.core.database.UntangleDatabase/10.json` 의 createSql 그대로.
        val FOCUS_RECORD_UPLOAD_STATE_DDL = listOf(
            "CREATE TABLE IF NOT EXISTS `focus_record_upload_state` (`record_id` TEXT NOT NULL, " +
                "`uploaded_at` TEXT NOT NULL, PRIMARY KEY(`record_id`), " +
                "FOREIGN KEY(`record_id`) REFERENCES `focus_records`(`id`) " +
                "ON UPDATE NO ACTION ON DELETE CASCADE )",
        )

        // `schemas/com.untangle.core.database.UntangleDatabase/11.json` 의 createSql 그대로.
        val VERSION_11_DDL = listOf(
            "CREATE TABLE IF NOT EXISTS `tasks` (`id` TEXT NOT NULL, `title` TEXT NOT NULL, " +
                "`memo` TEXT, `importance` INTEGER, `estimated_minutes` INTEGER, `due_date` TEXT, " +
                "`due_time` TEXT, `reminder_minutes_before` INTEGER, `planned_for` TEXT, " +
                "`source_excerpt` TEXT, `status` TEXT NOT NULL DEFAULT 'active', `parent_id` TEXT, " +
                "`sort_order` INTEGER NOT NULL, `source_session_id` TEXT, `edited_at` TEXT, " +
                "`created_at` TEXT NOT NULL, `updated_at` TEXT NOT NULL, `deleted_at` TEXT, " +
                "`remind_at` TEXT, `focused_seconds` INTEGER NOT NULL DEFAULT 0, " +
                "`completed_at` TEXT, `is_sample` INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(`id`), " +
                "FOREIGN KEY(`parent_id`) REFERENCES `tasks`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION )",
            "CREATE INDEX IF NOT EXISTS `index_tasks_parent_id` ON `tasks` (`parent_id`)",
            "CREATE INDEX IF NOT EXISTS `index_tasks_status` ON `tasks` (`status`)",
            "CREATE INDEX IF NOT EXISTS `index_tasks_planned_for` ON `tasks` (`planned_for`)",
            "CREATE TABLE IF NOT EXISTS `focus_records` (`id` TEXT NOT NULL, " +
                "`task_id` TEXT NOT NULL, `root_task_id` TEXT NOT NULL, " +
                "`started_at` TEXT NOT NULL, `ended_at` TEXT NOT NULL, " +
                "`seconds` INTEGER NOT NULL, `mode` TEXT NOT NULL, " +
                "`session_id` TEXT NOT NULL, `created_at` TEXT NOT NULL, " +
                "PRIMARY KEY(`id`))",
            "CREATE INDEX IF NOT EXISTS `index_focus_records_task_id` ON `focus_records` (`task_id`)",
            "CREATE INDEX IF NOT EXISTS `index_focus_records_root_task_id` ON `focus_records` (`root_task_id`)",
            "CREATE INDEX IF NOT EXISTS `index_focus_records_started_at` ON `focus_records` (`started_at`)",
        ) + TASK_SYNC_STATE_DDL + FOCUS_RECORD_UPLOAD_STATE_DDL

        // `schemas/com.untangle.core.database.UntangleDatabase/12.json` 의 createSql 그대로.
        val VERSION_12_DDL = listOf(
            "CREATE TABLE IF NOT EXISTS `tasks` (`id` TEXT NOT NULL, `title` TEXT NOT NULL, " +
                "`memo` TEXT, `importance` INTEGER, `estimated_minutes` INTEGER, `due_date` TEXT, " +
                "`due_time` TEXT, `reminder_minutes_before` INTEGER, `planned_for` TEXT, " +
                "`source_excerpt` TEXT, `status` TEXT NOT NULL DEFAULT 'active', `parent_id` TEXT, " +
                "`sort_order` INTEGER NOT NULL, `source_session_id` TEXT, `edited_at` TEXT, " +
                "`created_at` TEXT NOT NULL, `updated_at` TEXT NOT NULL, `deleted_at` TEXT, " +
                "`remind_at` TEXT, `focused_seconds` INTEGER NOT NULL DEFAULT 0, " +
                "`completed_at` TEXT, `is_sample` INTEGER NOT NULL DEFAULT 0, `planned_time` TEXT, " +
                "PRIMARY KEY(`id`), FOREIGN KEY(`parent_id`) REFERENCES `tasks`(`id`) " +
                "ON UPDATE NO ACTION ON DELETE NO ACTION )",
            "CREATE INDEX IF NOT EXISTS `index_tasks_parent_id` ON `tasks` (`parent_id`)",
            "CREATE INDEX IF NOT EXISTS `index_tasks_status` ON `tasks` (`status`)",
            "CREATE INDEX IF NOT EXISTS `index_tasks_planned_for` ON `tasks` (`planned_for`)",
            "CREATE TABLE IF NOT EXISTS `focus_records` (`id` TEXT NOT NULL, " +
                "`task_id` TEXT NOT NULL, `root_task_id` TEXT NOT NULL, " +
                "`started_at` TEXT NOT NULL, `ended_at` TEXT NOT NULL, " +
                "`seconds` INTEGER NOT NULL, `mode` TEXT NOT NULL, " +
                "`session_id` TEXT NOT NULL, `created_at` TEXT NOT NULL, " +
                "PRIMARY KEY(`id`))",
            "CREATE INDEX IF NOT EXISTS `index_focus_records_task_id` ON `focus_records` (`task_id`)",
            "CREATE INDEX IF NOT EXISTS `index_focus_records_root_task_id` ON `focus_records` (`root_task_id`)",
            "CREATE INDEX IF NOT EXISTS `index_focus_records_started_at` ON `focus_records` (`started_at`)",
        ) + TASK_SYNC_STATE_DDL + FOCUS_RECORD_UPLOAD_STATE_DDL

        // `schemas/com.untangle.core.database.UntangleDatabase/13.json` 의 createSql 그대로.
        val VERSION_13_DDL = VERSION_12_DDL + listOf(
            "CREATE TABLE IF NOT EXISTS `task_drop_state` (`task_id` TEXT NOT NULL, " +
                "`dropped_at` TEXT NOT NULL, PRIMARY KEY(`task_id`), " +
                "FOREIGN KEY(`task_id`) REFERENCES `tasks`(`id`) " +
                "ON UPDATE NO ACTION ON DELETE CASCADE )",
        )

        // `schemas/com.untangle.core.database.UntangleDatabase/14.json` 의 createSql 그대로.
        val VERSION_14_DDL = VERSION_13_DDL.filterNot { it.startsWith("CREATE INDEX IF NOT EXISTS `index_tasks_") } +
            listOf(
                "CREATE INDEX IF NOT EXISTS `index_tasks_parent_id_sort_order` ON `tasks` (`parent_id`, `sort_order`)",
                "CREATE INDEX IF NOT EXISTS `index_tasks_parent_id_planned_for` ON `tasks` (`parent_id`, `planned_for`)",
            )

        val VERSION_15_DDL = VERSION_14_DDL + listOf(
            "CREATE TABLE IF NOT EXISTS `engagement_events` (`event_id` TEXT NOT NULL, `installation_id` TEXT, " +
                "`sequence` INTEGER NOT NULL, `type` TEXT NOT NULL, `occurred_at` TEXT NOT NULL, " +
                "`properties` TEXT NOT NULL, `rejected_reason` TEXT, PRIMARY KEY(`event_id`))",
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_engagement_events_installation_id_sequence` " +
                "ON `engagement_events` (`installation_id`, `sequence`)",
            "CREATE TABLE IF NOT EXISTS `engagement_cursor` (`id` INTEGER NOT NULL, `installation_id` TEXT, " +
                "`next_sequence` INTEGER NOT NULL, `session_id` TEXT, PRIMARY KEY(`id`))",
            "CREATE TABLE IF NOT EXISTS `engagement_activity` (`source` TEXT NOT NULL, " +
                "`kind` TEXT NOT NULL, PRIMARY KEY(`source`))",
        )

        val VERSION_16_DDL = VERSION_15_DDL + listOf(
            "CREATE TABLE IF NOT EXISTS `event` (`event_id` INTEGER NOT NULL, `calendar_id` INTEGER NOT NULL, " +
                "`original_start_millis` INTEGER NOT NULL, `begin_millis` INTEGER NOT NULL, " +
                "`end_millis` INTEGER NOT NULL, `is_all_day` INTEGER NOT NULL, `time_zone` TEXT, " +
                "`original_event_id` INTEGER, `ical_uid` TEXT, `sync_id` TEXT, `original_sync_id` TEXT, `title` TEXT, " +
                "`location` TEXT, `description` TEXT, `rrule` TEXT, `content_hash` INTEGER NOT NULL, " +
                "PRIMARY KEY(`event_id`, `original_start_millis`))",
            "CREATE INDEX IF NOT EXISTS `index_event_begin_millis_end_millis` ON `event` (`begin_millis`, `end_millis`)",
            "CREATE TABLE IF NOT EXISTS `event_sync_state` (`id` INTEGER NOT NULL, " +
                "`range_start_millis` INTEGER NOT NULL, `range_end_millis` INTEGER NOT NULL, " +
                "`range_time_zone` TEXT NOT NULL, `calendar_color` INTEGER, `full_hash` INTEGER NOT NULL, " +
                "PRIMARY KEY(`id`))",
            "CREATE TABLE IF NOT EXISTS `calendar_link` (`id` INTEGER NOT NULL, `account_name` TEXT NOT NULL, " +
                "`account_type` TEXT NOT NULL, `calendar_id` INTEGER NOT NULL, `calendar_sync_id` TEXT, " +
                "PRIMARY KEY(`id`))",
        )
    }
}

private data class TaskRow(
    val status: String,
    val completedAt: String?,
    val updatedAt: String,
    val plannedFor: String?,
    val remindAt: String?,
    val editedAt: String?,
)

private data class ReminderSeed(
    val plannedFor: String?,
    val remindAt: String?,
    val status: String = "active",
    val parentId: String? = null,
    val deletedAt: String? = null,
)

private data class PlannedRow(
    val plannedFor: String?,
    val plannedTime: String?,
    val remindAt: String?,
    val updatedAt: String,
)

private data class TodaySeed(
    val plannedFor: String,
    val status: String = "active",
    val remindAt: String? = null,
    val parentId: String? = null,
    val deletedAt: String? = null,
    val isSample: Boolean = false,
    val completedAt: String? = null,
)

private data class TodayRow(
    val title: String,
    val memo: String?,
    val status: String,
    val plannedFor: String?,
    val plannedTime: String?,
    val remindAt: String?,
    val editedAt: String?,
    val completedAt: String?,
    val isSample: Int,
    val updatedAt: String,
)

private fun Cursor.toTodayRows(): Map<String, TodayRow> = buildMap {
    while (moveToNext()) {
        put(
            getString(0),
            TodayRow(
                title = getString(1),
                memo = getString(2),
                status = getString(3),
                plannedFor = getString(4),
                plannedTime = getString(5),
                remindAt = getString(6),
                editedAt = getString(7),
                completedAt = getString(8),
                isSample = getInt(9),
                updatedAt = getString(10),
            ),
        )
    }
}

private fun Cursor.toPlannedRows(): Map<String, PlannedRow> = buildMap {
    while (moveToNext()) {
        put(
            getString(0),
            PlannedRow(
                plannedFor = getString(1),
                plannedTime = getString(2),
                remindAt = getString(3),
                updatedAt = getString(4),
            ),
        )
    }
}

private fun Cursor.toTaskRows(): Map<String, TaskRow> = buildMap {
    while (moveToNext()) {
        put(
            getString(0),
            TaskRow(
                status = getString(1),
                completedAt = getString(2),
                updatedAt = getString(3),
                plannedFor = getString(4),
                remindAt = getString(5),
                editedAt = getString(6),
            ),
        )
    }
}

private fun SQLiteDatabase.queryTaskCount(): Int =
    rawQuery("SELECT COUNT(*) FROM tasks", null).use { cursor ->
        cursor.moveToFirst()
        cursor.getInt(0)
    }

private fun androidx.sqlite.db.SupportSQLiteDatabase.queryTaskCount(): Int =
    query("SELECT COUNT(*) FROM tasks").use { cursor ->
        cursor.moveToFirst()
        cursor.getInt(0)
    }
