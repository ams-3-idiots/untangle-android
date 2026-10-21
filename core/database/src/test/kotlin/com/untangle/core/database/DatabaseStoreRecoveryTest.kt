package com.untangle.core.database

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.untangle.core.cache.CacheCleaner
import com.untangle.core.cache.StoreRecovery
import com.untangle.core.database.di.DatabaseModule
import com.untangle.core.database.di.buildUntangleDatabase
import com.untangle.core.database.model.TaskEntity
import java.io.File
import java.io.IOException
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DatabaseStoreRecoveryTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val databaseFile get() = context.getDatabasePath(DATABASE_NAME)
    private val databaseFiles get() = listOf("", "-wal", "-shm", "-journal")
        .map { File(databaseFile.path + it) }

    @After
    fun tearDown() {
        databaseFiles.filter { it.isDirectory }.forEach { it.deleteRecursively() }
        context.deleteDatabase(DATABASE_NAME)
        context.deleteDatabase(INDEPENDENT_DATABASE_NAME)
        File(context.filesDir, "recovery-unrelated-file").delete()
    }

    @Test
    fun `failed cleanup is replayed before reopening Room and preserves independent storage`() = runTest {
        val recovery = newRecovery()
        recovery.recoverBeforeOpen()
        val failure = IOException("cleanup failed")
        val unrelatedFile = File(context.filesDir, "recovery-unrelated-file").apply {
            parentFile?.mkdirs()
            writeText("retained")
        }
        buildUntangleDatabase(context, INDEPENDENT_DATABASE_NAME).use { independent ->
            independent.taskDao().upsert(task("independent"))
        }
        buildUntangleDatabase(context, DATABASE_NAME).use { database ->
            database.taskDao().upsert(task("old-account"))
            recovery.beginSessionCleanup()

            val result = runCatching {
                recovery.cleaner(DATABASE_NAME, databaseFiles, CacheCleaner { throw failure }).clear()
            }

            assertThat(result.exceptionOrNull()).isSameInstanceAs(failure)
            assertThat(recovery.hasPendingSessionCleanup()).isTrue()
            assertThat(database.taskDao().getTask("old-account")).isEqualTo(task("old-account"))
        }
        assertThat(databaseFile.exists()).isTrue()

        val restartedRecovery = newRecovery()
        restartedRecovery.recoverBeforeOpen()

        assertThat(databaseFiles.filter { it.exists() }).isEmpty()
        DatabaseModule.provideUntangleDatabase(context, restartedRecovery).use { reopened ->
            assertThat(taskCount(reopened)).isEqualTo(0)
            reopened.taskDao().upsert(task("new-account"))
            assertThat(reopened.taskDao().getTask("new-account")).isEqualTo(task("new-account"))
        }
        buildUntangleDatabase(context, INDEPENDENT_DATABASE_NAME).use { independent ->
            assertThat(independent.taskDao().getTask("independent")).isEqualTo(task("independent"))
        }
        assertThat(unrelatedFile.readText()).isEqualTo("retained")
        assertThat(restartedRecovery.hasPendingSessionCleanup()).isTrue()
        restartedRecovery.completeSessionCleanup()
        assertThat(newRecovery().hasPendingSessionCleanup()).isFalse()
    }

    @Test
    fun `restart without a cleanup marker preserves persisted Room rows`() = runTest {
        newRecovery().recoverBeforeOpen()
        buildUntangleDatabase(context, DATABASE_NAME).use { database ->
            database.taskDao().upsert(task("existing-account"))
        }

        val restartedRecovery = newRecovery()
        restartedRecovery.recoverBeforeOpen()

        assertThat(restartedRecovery.hasPendingSessionCleanup()).isFalse()
        DatabaseModule.provideUntangleDatabase(context, restartedRecovery).use { reopened ->
            assertThat(taskCount(reopened)).isEqualTo(1)
            assertThat(reopened.taskDao().getTask("existing-account"))
                .isEqualTo(task("existing-account"))
        }
    }

    @Test
    fun `Room provider refuses to open when a database sidecar cannot be reset`() = runTest {
        val recovery = newRecovery()
        recovery.recoverBeforeOpen()
        buildUntangleDatabase(context, DATABASE_NAME).use { database ->
            database.taskDao().upsert(task("old-account"))
            val result = runCatching {
                recovery.cleaner(DATABASE_NAME, databaseFiles, CacheCleaner {
                    throw IOException("cleanup failed")
                }).clear()
            }
            assertThat(result.exceptionOrNull()).isInstanceOf(IOException::class.java)
        }
        val blockedSidecar = File(databaseFile.path + "-journal")
        assertThat(blockedSidecar.mkdir()).isTrue()
        File(blockedSidecar, "block-deletion").writeText("retained")

        val restartedRecovery = newRecovery()
        restartedRecovery.recoverBeforeOpen()

        assertThat(restartedRecovery.hasPendingSessionCleanup()).isTrue()
        blockedSidecar.deleteRecursively()
        DatabaseModule.provideUntangleDatabase(context, restartedRecovery).use { reopened ->
            val result = runCatching { reopened.taskDao().getTask("old-account") }
            assertThat(result.exceptionOrNull()).isInstanceOf(IOException::class.java)
        }
    }

    private fun newRecovery() = StoreRecovery(
        dataDirectory = File(context.applicationInfo.dataDir),
        journalDirectory = File(temporaryFolder.root, "recovery"),
    )

    private fun task(id: String) = TaskEntity(
        id = id,
        title = "task-$id",
        sortOrder = 1024,
        createdAt = "2026-10-21T00:00:00.000Z",
        updatedAt = "2026-10-21T00:00:00.000Z",
    )

    private fun taskCount(database: UntangleDatabase): Int =
        database.openHelper.writableDatabase.query("SELECT COUNT(*) FROM tasks").use { cursor ->
            check(cursor.moveToFirst())
            cursor.getInt(0)
        }

    private inline fun <T> UntangleDatabase.use(block: (UntangleDatabase) -> T): T =
        try {
            block(this)
        } finally {
            close()
        }

    private companion object {
        const val DATABASE_NAME = "untangle-database"
        const val INDEPENDENT_DATABASE_NAME = "recovery-independent-database"
    }
}
