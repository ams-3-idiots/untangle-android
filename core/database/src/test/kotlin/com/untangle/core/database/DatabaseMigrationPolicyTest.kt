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
 * Behaviour lock for the destructive-migration boundary of [buildUntangleDatabase].
 *
 * `tasks` is the only copy of the user's data, so the boundary is what stands between a version
 * bump and permanent data loss. Both tests seed a database file at a chosen `user_version` and then
 * open it through the production builder:
 *
 *  - below the boundary (dev-stage versions) opening must succeed by recreating;
 *  - at or above it opening must throw, leaving the rows on disk.
 *
 * The second test is the one that matters: a blanket `fallbackToDestructiveMigration` makes it fail,
 * because Room then wipes silently instead of throwing.
 *
 * `@Config(sdk = [34])`: Robolectric 4.14.1 supports SDK <= 35 while `compileSdk` is 36.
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

        // Dev-stage rows are expendable: the open succeeds and Room recreates its own schema.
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
     * Writes a database file carrying one row and the given `user_version`, standing in for what an
     * install left on disk. The table only needs to be recognisable afterwards, not schema-exact —
     * Room decides on the version alone, before it validates any schema.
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
         * A version outside the dev-stage allowlist. Opening it with version-6 code exercises the
         * same missing-migration decision a future version bump hits from the other direction —
         * this module cannot instantiate a version-7 database class to drive the upgrade directly.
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
