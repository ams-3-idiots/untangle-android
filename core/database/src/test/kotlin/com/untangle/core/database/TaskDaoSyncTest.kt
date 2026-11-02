package com.untangle.core.database

import com.google.common.truth.Truth.assertThat
import com.untangle.core.database.dao.TaskSyncStateDao
import com.untangle.core.database.model.MeasurementStatus
import com.untangle.core.database.model.TaskSyncStateEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 서버로 보낼 행의 판정 — [TaskDao.getPendingSync] 와 `task_sync_state` 행이 할 일 행을 따라 사라지는 것.
 * [TaskSyncStateDao] 를 쓰는 유일한 파일.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
internal class TaskDaoSyncTest : TaskDaoTestBase() {

    private lateinit var syncStateDao: TaskSyncStateDao

    @Before
    fun setUpSyncState() {
        syncStateDao = db.taskSyncStateDao()
    }

    private companion object {
        /** 상한 자체를 보는 테스트 말고는 전부 담기는 크기. */
        const val LIMIT = 100
    }

    @Test
    fun getPendingSync_dropsARowOnlyWhileItsSyncedStampMatches() = runTest {
        seed(task(id = "t", sortOrder = 1024, updatedAt = T0))
        assertThat(dao.getPendingSync(LIMIT).map { it.id }).containsExactly("t")

        syncStateDao.upsert(syncState(taskId = "t", syncedUpdatedAt = T0))
        assertThat(dao.getPendingSync(LIMIT)).isEmpty()

        // 어느 쓰기든 `updated_at` 을 갱신하므로 그 행은 다시 미전송이 된다 — 이것이 큐 없이
        // 미전송을 알아내는 유일한 근거다.
        dao.updateTitle("t", title = "edited", editedAt = T1, updatedAt = T1)

        assertThat(dao.getPendingSync(LIMIT).map { it.id }).containsExactly("t")
    }

    @Test
    fun observeHasPendingSync_agreesWithGetPendingSync() = runTest {
        seed(task(id = "sample").copy(isSample = true))
        assertThat(dao.observeHasPendingSync().first()).isFalse()

        seed(task(id = "t", updatedAt = T0))
        assertThat(dao.observeHasPendingSync().first()).isTrue()

        syncStateDao.upsert(syncState(taskId = "t", syncedUpdatedAt = T0))
        assertThat(dao.observeHasPendingSync().first()).isFalse()
        assertThat(dao.getPendingSync(LIMIT)).isEmpty()
    }

    @Test
    fun getPendingSync_treatsAStateRowThatWasNeverSentAsPending() = runTest {
        seed(task(id = "t", sortOrder = 1024, updatedAt = T0))
        // 마이그레이션이 만드는 모양 — 상태 행은 있고 전송 스탬프는 비어 있다.
        syncStateDao.upsert(syncState(taskId = "t", syncedUpdatedAt = null))

        assertThat(dao.getPendingSync(LIMIT).map { it.id }).containsExactly("t")
    }

    @Test
    fun getPendingSync_carriesSoftDeletedRows() = runTest {
        seed(task(id = "t", sortOrder = 1024))
        syncStateDao.upsert(syncState(taskId = "t", syncedUpdatedAt = T0))

        dao.softDeleteWithSubtasks("t", deletedAt = T1, updatedAt = T1)

        // soft delete 가드의 문서화 예외 — 지워진 행이야말로 서버에 삭제를 알려야 한다.
        assertThat(dao.getPendingSync(LIMIT).map { it.id }).containsExactly("t")
    }

    @Test
    fun getPendingSync_putsParentsBeforeChildrenEvenWhenTheChildIsOlder() = runTest {
        seed(
            task(id = "p", sortOrder = 1024, createdAt = T1, updatedAt = T1),
            task(id = "c", parentId = "p", sortOrder = 1024, createdAt = T0, updatedAt = T0),
        )

        // 생성 시각만으로 정렬하면 자식이 앞선다 — 부모 우선이 그것을 덮는지 본다.
        assertThat(dao.getPendingSync(LIMIT).map { it.id }).containsExactly("p", "c").inOrder()
    }

    @Test
    fun getPendingSync_stopsAtTheLimitSoOneRunCostsTheSameRegardlessOfRowCount() = runTest {
        seed(
            task(id = "a", sortOrder = 1024, createdAt = T0),
            task(id = "b", sortOrder = 2048, createdAt = E0),
            task(id = "c", sortOrder = 3072, createdAt = T1),
        )

        assertThat(dao.getPendingSync(limit = 2).map { it.id }).containsExactly("a", "b").inOrder()
    }

    @Test
    fun getPendingSync_skipsSampleRowsWhetherNewEditedOrDeleted() = runTest {
        seed(
            task(id = "sample", sortOrder = 1024).copy(isSample = true),
            task(id = "sample-child", parentId = "sample", sortOrder = 1024).copy(isSample = true),
            task(id = "sample-deleted", sortOrder = 2048, deletedAt = T1, updatedAt = T1).copy(isSample = true),
            task(id = "sample-edited", sortOrder = 3072, updatedAt = T1).copy(isSample = true),
        )
        syncStateDao.upsert(syncState(taskId = "sample-edited", syncedUpdatedAt = T0))

        assertThat(dao.getPendingSync(LIMIT)).isEmpty()
    }

    @Test
    fun getPendingSync_stillCarriesEachNonSampleBranchNextToASampleRow() = runTest {
        seed(
            task(id = "sample", sortOrder = 512).copy(isSample = true),
            task(id = "no-state", sortOrder = 1024, createdAt = T0),
            task(id = "never-sent", sortOrder = 2048, createdAt = T1),
            task(id = "edited", sortOrder = 3072, createdAt = E0, updatedAt = T1),
        )
        syncStateDao.upsert(syncState(taskId = "never-sent", syncedUpdatedAt = null))
        syncStateDao.upsert(syncState(taskId = "edited", syncedUpdatedAt = T0))

        assertThat(dao.getPendingSync(LIMIT).map { it.id })
            .containsExactly("edited", "no-state", "never-sent")
    }

    @Test
    fun deleteAll_takesSyncStateRowsWithIt() = runTest {
        seed(task(id = "t", sortOrder = 1024))
        syncStateDao.upsert(syncState(taskId = "t", syncedUpdatedAt = T0))
        assertThat(syncStateDao.get("t")).isNotNull()

        dao.deleteAll()

        // 지워진 계정의 revision 이 남으면 다음 계정의 `If-Match` 가 어긋난다.
        assertThat(syncStateDao.get("t")).isNull()
    }

    @Test
    fun deleteAll_takesDropStateRowsWithIt() = runTest {
        seed(task(id = "t", sortOrder = 1024))
        dao.setDroppedAt("t", T1)
        assertThat(dropStateRowCount()).isEqualTo(1)

        dao.deleteAll()

        assertThat(dropStateRowCount()).isEqualTo(0)
    }

    private fun dropStateRowCount(): Int =
        db.query("SELECT COUNT(*) FROM task_drop_state", null).use { cursor ->
            cursor.moveToFirst()
            cursor.getInt(0)
        }

    private fun syncState(
        taskId: String,
        syncedUpdatedAt: String?,
        lastServerRevision: Long? = null,
    ) = TaskSyncStateEntity(
        taskId = taskId,
        measurementStatus = MeasurementStatus.OBSERVABLE,
        lastServerRevision = lastServerRevision,
        syncedUpdatedAt = syncedUpdatedAt,
    )
}
