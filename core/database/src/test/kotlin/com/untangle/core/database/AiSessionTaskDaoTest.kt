package com.untangle.core.database

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.untangle.core.database.dao.AiSessionTaskDao
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.model.AiSessionTaskEntity
import com.untangle.core.database.model.TaskEntity
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// `@Config(sdk = [34])`: Robolectric 4.14.1 supports SDK <= 35 while `compileSdk` is 36 —
// booting the default fails.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AiSessionTaskDaoTest {

    private lateinit var db: UntangleDatabase
    private lateinit var dao: AiSessionTaskDao
    private lateinit var taskDao: TaskDao

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            UntangleDatabase::class.java,
        ).allowMainThreadQueries().build()
        dao = db.aiSessionTaskDao()
        taskDao = db.taskDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private companion object {
        const val T0 = "2026-01-01T00:00:00.000Z"
        const val S1 = "session-1"
        const val S2 = "session-2"
    }

    private suspend fun seedTasks(vararg ids: String) = ids.forEachIndexed { index, id ->
        taskDao.upsert(
            TaskEntity(
                id = id,
                title = "task-$id",
                sortOrder = (index + 1) * 1024L,
                createdAt = T0,
                updatedAt = T0,
            ),
        )
    }

    private fun rows(vararg pairs: Pair<String, String>) =
        pairs.map { (session, task) -> AiSessionTaskEntity(sessionId = session, taskId = task) }

    @Test
    fun upsertAll_thenGetTaskIds_scopesToTheSession() = runTest {
        seedTasks("a", "b", "c")

        dao.upsertAll(rows(S1 to "a", S1 to "b", S2 to "c"))

        assertThat(dao.getTaskIds(S1)).containsExactly("a", "b")
        assertThat(dao.getTaskIds(S2)).containsExactly("c")
        assertThat(dao.getTaskIds("session-unknown")).isEmpty()
    }

    /** 복합 PK 라 같은 (session, task) 를 다시 실으면 행이 늘지 않는다. */
    @Test
    fun upsertAll_isIdempotentForTheSamePair() = runTest {
        seedTasks("a")

        dao.upsertAll(rows(S1 to "a"))
        dao.upsertAll(rows(S1 to "a"))

        assertThat(dao.getTaskIds(S1)).containsExactly("a")
    }

    @Test
    fun delete_removesOnlyTheNamedPairsWithinTheSession() = runTest {
        seedTasks("a", "b", "c")
        dao.upsertAll(rows(S1 to "a", S1 to "b", S1 to "c", S2 to "a"))

        dao.delete(S1, listOf("a", "c"))

        assertThat(dao.getTaskIds(S1)).containsExactly("b")
        // 다른 세션의 같은 task_id 는 남는다 — 삭제는 세션으로 스코프된다.
        assertThat(dao.getTaskIds(S2)).containsExactly("a")
    }

    @Test
    fun deleteSession_removesEveryRowOfThatSessionOnly() = runTest {
        seedTasks("a", "b", "c")
        dao.upsertAll(rows(S1 to "a", S1 to "b", S2 to "c"))

        dao.deleteSession(S1)

        assertThat(dao.getTaskIds(S1)).isEmpty()
        assertThat(dao.getTaskIds(S2)).containsExactly("c")
    }

    /** 소속 행은 관계일 뿐이라 task 행이 사라지면 함께 사라져야 한다(CASCADE). */
    @Test
    fun deleteAllTasks_cascadesTheMembershipRowsAway() = runTest {
        seedTasks("a", "b")
        dao.upsertAll(rows(S1 to "a", S2 to "b"))

        taskDao.deleteAll()

        assertThat(dao.getTaskIds(S1)).isEmpty()
        assertThat(dao.getTaskIds(S2)).isEmpty()
    }

    /** soft delete 는 물리 행을 남기므로 CASCADE 를 태우지 않는다 — 소속은 그대로다. */
    @Test
    fun softDeletingATask_keepsTheMembershipRow() = runTest {
        seedTasks("a")
        dao.upsertAll(rows(S1 to "a"))

        taskDao.softDelete("a", deletedAt = T0, updatedAt = T0)

        assertThat(dao.getTaskIds(S1)).containsExactly("a")
    }

    @Test
    fun upsertAll_rejectsATaskIdThatDoesNotExist() {
        assertThrows(SQLiteConstraintException::class.java) {
            runBlocking { dao.upsertAll(rows(S1 to "ghost")) }
        }
    }
}
