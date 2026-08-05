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
 * 두 번째 테스트가 핵심이다 — 포괄적 `fallbackToDestructiveMigration` 이면 Room 이 던지는 대신 조용히
 * 지우므로 그 테스트가 실패한다.
 *
 * `@Config(sdk = [34])`: Robolectric 4.14.1 은 SDK <= 35 만 지원하는데 `compileSdk` 는 36 이다.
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

    // ---- Fixtures ---------------------------------------------------------

    /**
     * 테이블이 스키마까지 정확할 필요는 없다 — Room 은 스키마를 검증하기 **전에** 버전만 보고
     * 판단한다.
     */
    private fun seedDatabase(userVersion: Int) {
        val file = context.getDatabasePath(DB_NAME)
        file.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            db.execSQL("CREATE TABLE tasks (id TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL)")
            db.execSQL("INSERT INTO tasks (id, title) VALUES ('seeded', 'a task the user typed')")
            db.version = userVersion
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

        /**
         * dev-stage 허용 목록 밖의 버전. 이 모듈은 version 7 database 클래스를 만들어 업그레이드를
         * 직접 몰 수 없어, 반대 방향에서 같은 "마이그레이션 없음" 판정을 태운다.
         */
        const val SHIPPED_VERSION_AHEAD_OF_CODE = 7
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
