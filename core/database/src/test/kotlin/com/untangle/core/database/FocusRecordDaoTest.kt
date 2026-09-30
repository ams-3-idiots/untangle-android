package com.untangle.core.database

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.untangle.core.database.dao.FocusRecordDao
import com.untangle.core.database.dao.FocusRecordUploadStateDao
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.di.DatabaseModule
import com.untangle.core.database.model.FocusRecordEntity
import com.untangle.core.database.model.FocusRecordUploadStateEntity
import com.untangle.core.database.model.TaskEntity
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// `@Config(sdk = [34])`: Robolectric 4.14.1 은 SDK <= 35 만 지원하는데 `compileSdk` 는 36 이다.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FocusRecordDaoTest {

    private lateinit var db: UntangleDatabase
    private lateinit var dao: FocusRecordDao
    private lateinit var uploadStateDao: FocusRecordUploadStateDao
    private lateinit var taskDao: TaskDao
    private lateinit var transactions: TransactionRunner

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            UntangleDatabase::class.java,
        ).build()
        dao = db.focusRecordDao()
        uploadStateDao = db.focusRecordUploadStateDao()
        taskDao = db.taskDao()
        // 실 저장 경로(`feature:timer`)가 Hilt 로 받는 것과 같은 구현이라야 롤백 단언이 실물을 잰다.
        transactions = DatabaseModule.provideTransactionRunner(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun getByTask_returnsThatTasksSegmentsInStartOrder() = runTest {
        taskDao.upsert(task("root"))
        dao.insert(record(id = "r2", taskId = "root", startedAt = T2, endedAt = T3, seconds = 600))
        dao.insert(record(id = "r1", taskId = "root", startedAt = T0, endedAt = T1, seconds = 300))
        dao.insert(record(id = "other", taskId = "elsewhere"))

        val rows = dao.getByTask("root")

        assertThat(rows.map { it.id }).containsExactly("r1", "r2").inOrder()
        assertThat(rows.first()).isEqualTo(
            record(id = "r1", taskId = "root", startedAt = T0, endedAt = T1, seconds = 300),
        )
    }

    @Test
    fun getByTask_readsTheSubtaskRowNotItsParent() = runTest {
        taskDao.upsert(task("root"))
        taskDao.upsert(task("child", parentId = "root"))
        dao.insert(record(id = "r", taskId = "child", rootTaskId = "root"))

        assertThat(dao.getByTask("child").map { it.id }).containsExactly("r")
        assertThat(dao.getByTask("root")).isEmpty()
    }

    @Test
    fun aFailedTransaction_leavesNeitherTheSegmentNorTheRunningTotal() = runTest {
        taskDao.upsert(task("root", focusedSeconds = 300))

        val failure = runCatching {
            transactions.run {
                dao.insert(record(id = "r", taskId = "root", seconds = 120))
                taskDao.addFocusedSeconds("root", seconds = 120, updatedAt = T1)
                error("write failed midway")
            }
        }

        assertThat(failure.isFailure).isTrue()
        assertThat(dao.getByTask("root")).isEmpty()
        assertThat(taskDao.getTask("root")!!.focusedSeconds).isEqualTo(300)
    }

    @Test
    fun aCommittedTransaction_appliesBothWrites() = runTest {
        taskDao.upsert(task("root", focusedSeconds = 300))

        transactions.run {
            dao.insert(record(id = "r", taskId = "root", seconds = 120))
            taskDao.addFocusedSeconds("root", seconds = 120, updatedAt = T1)
        }

        assertThat(dao.getByTask("root").map { it.seconds }).containsExactly(120)
        assertThat(taskDao.getTask("root")!!.focusedSeconds).isEqualTo(420)
    }

    @Test
    fun getPendingUpload_dropsASegmentOnlyOnceItsUploadIsConfirmed() = runTest {
        taskDao.upsert(task("root"))
        dao.insert(record(id = "r1", startedAt = T0, endedAt = T1, createdAt = T1))
        dao.insert(record(id = "r2", startedAt = T2, endedAt = T3, createdAt = T3))
        assertThat(dao.getPendingUpload(LIMIT).map { it.id }).containsExactly("r1", "r2").inOrder()

        uploadStateDao.upsert(FocusRecordUploadStateEntity(recordId = "r1", uploadedAt = T3))

        // 확인은 구간 id 로만 한다 — 타이머의 session_id 로 중복을 제거하면 한 실행의 여러 구간이
        // 한꺼번에 사라진다.
        assertThat(dao.getPendingUpload(LIMIT).map { it.id }).containsExactly("r2")
    }

    @Test
    fun getPendingUpload_skipsSegmentsWhoseRootIsASampleButKeepsTheRest() = runTest {
        taskDao.upsert(task("sample-root").copy(isSample = true))
        taskDao.upsert(task("sample-child", parentId = "sample-root").copy(isSample = true))
        taskDao.upsert(task("real"))
        dao.insert(record(id = "on-sample", taskId = "sample-root", createdAt = T0))
        dao.insert(record(id = "on-sample-child", taskId = "sample-child", rootTaskId = "sample-root", createdAt = T1))
        dao.insert(record(id = "on-real", taskId = "real", createdAt = T2))
        // tasks 행이 없는 구간은 지금처럼 업로드 대상이다 — JOIN 이 아니라 NOT EXISTS 여야 한다.
        dao.insert(record(id = "no-task-row", taskId = "gone", createdAt = T3))

        assertThat(dao.getPendingUpload(LIMIT).map { it.id }).containsExactly("on-real", "no-task-row").inOrder()
    }

    @Test
    fun getPendingUpload_stopsAtTheLimit() = runTest {
        taskDao.upsert(task("root"))
        dao.insert(record(id = "r1", createdAt = T0))
        dao.insert(record(id = "r2", createdAt = T1))
        dao.insert(record(id = "r3", createdAt = T2))

        assertThat(dao.getPendingUpload(limit = 2).map { it.id }).containsExactly("r1", "r2").inOrder()
    }

    @Test
    fun deleteAll_takesTheUploadMarksWithItSoTheNextAccountInheritsNothing() = runTest {
        taskDao.upsert(task("root"))
        dao.insert(record(id = "r1"))
        uploadStateDao.upsert(FocusRecordUploadStateEntity(recordId = "r1", uploadedAt = T1))

        dao.deleteAll()

        assertThat(dao.getByTask("root")).isEmpty()
        // 외래 키가 표식도 함께 지운다 — 남으면 같은 id 의 새 구간이 올라가지 않은 채 대상에서 빠진다.
        assertThat(dao.getPendingUpload(LIMIT)).isEmpty()
        dao.insert(record(id = "r1"))
        assertThat(dao.getPendingUpload(LIMIT).map { it.id }).containsExactly("r1")
    }

    private fun task(
        id: String,
        parentId: String? = null,
        focusedSeconds: Int = 0,
    ) = TaskEntity(
        id = id,
        title = "task-$id",
        parentId = parentId,
        plannedFor = "2026-06-01",
        sortOrder = 1024,
        createdAt = T0,
        updatedAt = T0,
        focusedSeconds = focusedSeconds,
    )

    private fun record(
        id: String,
        taskId: String = "root",
        rootTaskId: String = taskId,
        startedAt: String = T0,
        endedAt: String = T1,
        seconds: Int = 300,
        mode: String = "focus",
        sessionId: String = "session",
        createdAt: String = T1,
    ) = FocusRecordEntity(
        id = id,
        taskId = taskId,
        rootTaskId = rootTaskId,
        startedAt = startedAt,
        endedAt = endedAt,
        seconds = seconds,
        mode = mode,
        sessionId = sessionId,
        createdAt = createdAt,
    )

    private companion object {
        const val T0 = "2026-06-01T09:00:00.000Z"
        const val T1 = "2026-06-01T09:10:00.000Z"
        const val T2 = "2026-06-01T11:00:00.000Z"
        const val T3 = "2026-06-01T11:15:00.000Z"
        const val LIMIT = 100
    }
}
