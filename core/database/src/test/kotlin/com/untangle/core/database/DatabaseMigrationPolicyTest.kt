package com.untangle.core.database

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.untangle.core.database.di.buildUntangleDatabase
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 두 번째 테스트가 핵심이다 — 포괄적 `fallbackToDestructiveMigration` 이면 Room 이 던지는 대신
 * 조용히 지우므로 그 테스트가 실패한다.
 *
 * Robolectric 4.14.1 은 SDK <= 35 만 지원하는데 `compileSdk` 는 36 이다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DatabaseMigrationPolicyTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @After
    fun tearDown() {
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

        // dev-stage 허용 목록 밖이면서 **코드 version 보다 앞선** 버전이어야 한다. 코드가 클래스를
        // 갖지 않는 버전으로의 업그레이드는 직접 몰 수 없어 반대 방향에서 같은 "마이그레이션 없음"
        // 판정을 태우는데, 코드 version 과 같아지면 Room 이 아무 판정도 하지 않아 vacuous 해진다.
        const val SHIPPED_VERSION_AHEAD_OF_CODE = 9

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
