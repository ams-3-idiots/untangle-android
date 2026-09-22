package com.untangle.core.database

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.dao.TaskSyncStateDao
import com.untangle.core.database.model.MeasurementStatus
import com.untangle.core.database.model.TaskEntity
import com.untangle.core.database.model.TaskSyncStateEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// `@Config(sdk = [34])`: Robolectric 4.14.1 supports SDK <= 35 while `compileSdk` is 36 —
// booting the default fails.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TaskDaoTest {

    private lateinit var db: UntangleDatabase
    private lateinit var dao: TaskDao
    private lateinit var syncStateDao: TaskSyncStateDao

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            UntangleDatabase::class.java,
        ).allowMainThreadQueries().build()
        dao = db.taskDao()
        syncStateDao = db.taskSyncStateDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private companion object {
        const val T0 = "2026-01-01T00:00:00.000Z"
        const val T1 = "2026-06-01T12:00:00.000Z"
        const val E1 = "2026-06-02T09:30:00.000Z"
        const val E0 = "2026-02-02T02:02:02.000Z"

        // 날짜 필터는 정확 일치라 `planned_for IS NULL` 로 둔 행은 날짜 기반 읽기에서 통째로
        // 사라진다 — 픽스처 기본값 [DAY] 가 없으면 그 단언들이 vacuous green 이 된다.
        const val DAY = "2026-06-01"
        const val TODAY = "2026-06-10"
        const val DAY_PREV = "2026-06-09"
        const val DAY_OLD = "2026-06-05"
        const val DAY_OLDEST = "2026-06-02"
        const val DAY_FUTURE = "2026-06-11"

        /** 상한 자체를 보는 테스트 말고는 전부 담기는 크기. */
        const val LIMIT = 100
    }

    private fun task(
        id: String,
        title: String = "task-$id",
        memo: String? = null,
        importance: Int? = null,
        estimatedMinutes: Int? = null,
        sourceExcerpt: String? = null,
        status: String = "active",
        parentId: String? = null,
        plannedFor: String? = DAY,
        sortOrder: Long = 1024,
        editedAt: String? = null,
        createdAt: String = T0,
        updatedAt: String = T0,
        deletedAt: String? = null,
        remindAt: String? = null,
        focusedSeconds: Int = 0,
        completedAt: String? = null,
    ) = TaskEntity(
        id = id,
        title = title,
        memo = memo,
        importance = importance,
        estimatedMinutes = estimatedMinutes,
        sourceExcerpt = sourceExcerpt,
        status = status,
        parentId = parentId,
        plannedFor = plannedFor,
        sortOrder = sortOrder,
        editedAt = editedAt,
        createdAt = createdAt,
        updatedAt = updatedAt,
        deletedAt = deletedAt,
        remindAt = remindAt,
        focusedSeconds = focusedSeconds,
        completedAt = completedAt,
    )

    /** 자기참조 FK 때문에 부모가 자식보다 먼저 와야 한다. */
    private suspend fun seed(vararg tasks: TaskEntity) = tasks.forEach { dao.upsert(it) }

    /**
     * 물리 행을 DAO 를 우회해 직접 읽는다 — 모든 DAO 읽기가 소프트 삭제 행을 가리므로
     * "이 삭제된 행은 건드려지지 않았다"는 [TaskDao.getTask] 로 표현할 수 없다(어느 쪽이든 null).
     */
    private fun rawColumn(id: String, column: String): String? =
        db.query("SELECT $column FROM tasks WHERE id = ?", arrayOf<Any?>(id)).use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }

    @Test
    fun observeHome_ordersActiveByImportanceNullLastThenSortOrder_thenDoneBySortOrderOnly() = runTest {
        seed(
            task(id = "iNull", importance = null, sortOrder = 1024),
            task(id = "i3", importance = 3, sortOrder = 1024),
            task(id = "i2b", importance = 2, sortOrder = 2048),
            task(id = "i2a", importance = 2, sortOrder = 1024),
            task(id = "i1", importance = 1, sortOrder = 1024),
            // done 행의 importance 를 sort_order 와 어긋나게 둔다 — done 블록이 importance 를
            // 따르면 여기서 갈라진다.
            task(id = "dHigh", importance = 1, status = "done", sortOrder = 2048),
            task(id = "dLow", importance = 3, status = "done", sortOrder = 1024),
            task(id = "dNull", importance = null, status = "done", sortOrder = 3072),
        )

        assertThat(dao.observeHome(DAY).first().map { it.id })
            .containsExactly("i1", "i2a", "i2b", "i3", "iNull", "dLow", "dHigh", "dNull")
            .inOrder()
    }

    @Test
    fun observeHome_appendsChildrenAfterAllParents_inSortOrderOnly() = runTest {
        seed(
            task(id = "pA", importance = 2, sortOrder = 1024),
            task(id = "pB", importance = 1, sortOrder = 2048),
            task(id = "pD", status = "done", sortOrder = 3072),
            task(id = "cA1", parentId = "pA", importance = 1, status = "done", sortOrder = 3072),
            task(id = "cA2", parentId = "pA", importance = null, sortOrder = 1024),
            task(id = "cB1", parentId = "pB", importance = 3, sortOrder = 2048),
            task(id = "cD1", parentId = "pD", importance = 2, status = "done", sortOrder = 4096),
        )

        assertThat(dao.observeHome(DAY).first().map { it.id })
            .containsExactly("pB", "pA", "pD", "cA2", "cB1", "cA1", "cD1")
            .inOrder()
    }

    @Test
    fun observeHome_includesOldDatedChildrenOfARestoredParent() = runTest {
        seed(
            task(id = "carried", plannedFor = DAY_PREV, sortOrder = 1024),
            task(id = "carriedChild", parentId = "carried", plannedFor = DAY_PREV, sortOrder = 1024),
        )

        dao.archiveStaleActive(today = TODAY, updatedAt = T1)
        dao.restore("carried", plannedFor = TODAY, updatedAt = T1)

        assertThat(dao.getTask("carriedChild")!!.plannedFor).isEqualTo(DAY_PREV)
        assertThat(dao.observeHome(TODAY).first().map { it.id })
            .containsExactly("carried", "carriedChild")
            .inOrder()
    }

    @Test
    fun observeHome_excludesDeletedChildren_andChildrenOfOtherDayArchivedOrDeletedParents() = runTest {
        seed(
            task(id = "today", plannedFor = TODAY, sortOrder = 1024),
            task(id = "otherDay", plannedFor = DAY_PREV, sortOrder = 2048),
            task(id = "archived", plannedFor = TODAY, status = "archived", sortOrder = 3072),
            task(id = "deletedParent", plannedFor = TODAY, sortOrder = 4096, deletedAt = T1),
            task(id = "liveChild", parentId = "today", plannedFor = TODAY, sortOrder = 1024),
            task(
                id = "deletedChild",
                parentId = "today",
                plannedFor = TODAY,
                sortOrder = 2048,
                deletedAt = T1,
            ),
            task(id = "otherDayChild", parentId = "otherDay", plannedFor = TODAY, sortOrder = 1024),
            task(id = "archivedChild", parentId = "archived", plannedFor = TODAY, sortOrder = 1024),
            task(
                id = "deletedParentChild",
                parentId = "deletedParent",
                plannedFor = TODAY,
                sortOrder = 1024,
            ),
        )

        assertThat(dao.observeHome(TODAY).first().map { it.id })
            .containsExactly("today", "liveChild")
            .inOrder()
    }

    /** 이 쿼리가 막는 결함의 직접 표현 — 한 행이 active·done 두 리스트에 동시에 나타날 수 없다. */
    @Test
    fun observeHome_yieldsEveryRowExactlyOnce() = runTest {
        seed(
            task(id = "a1", importance = 1, sortOrder = 1024),
            task(id = "a2", importance = null, sortOrder = 2048),
            task(id = "d1", status = "done", sortOrder = 3072),
            task(id = "d2", importance = 2, status = "done", sortOrder = 4096),
        )

        val ids = dao.observeHome(DAY).first().map { it.id }

        assertThat(ids).hasSize(ids.toSet().size)
        assertThat(ids).containsExactly("a1", "a2", "d1", "d2")
    }

    @Test
    fun observeHome_matchesTheDayExactly_excludingUnassignedArchivedAndDeleted() = runTest {
        seed(
            task(id = "todayA", plannedFor = TODAY, status = "active", sortOrder = 1024),
            task(id = "todayD", plannedFor = TODAY, status = "done", sortOrder = 2048),
            task(id = "prevA", plannedFor = DAY_PREV, status = "active", sortOrder = 3072),
            task(id = "prevD", plannedFor = DAY_PREV, status = "done", sortOrder = 4096),
            task(id = "futureA", plannedFor = DAY_FUTURE, status = "active", sortOrder = 5120),
            task(id = "unassignedA", plannedFor = null, status = "active", sortOrder = 6144),
            task(id = "unassignedD", plannedFor = null, status = "done", sortOrder = 7168),
            task(id = "archived", plannedFor = TODAY, status = "archived", sortOrder = 8192),
            task(
                id = "deleted",
                plannedFor = TODAY,
                status = "active",
                sortOrder = 9216,
                deletedAt = T1,
            ),
        )

        assertThat(dao.observeHome(TODAY).first().map { it.id })
            .containsExactly("todayA", "todayD").inOrder()
        // 어제 키로 읽으면 어제 것만 — 쿼리에 상수 날짜가 박히면 여기서만 깨진다.
        assertThat(dao.observeHome(DAY_PREV).first().map { it.id })
            .containsExactly("prevA", "prevD").inOrder()
    }

    @Test
    fun observeHome_afterStatusFlip_stillYieldsTheRowExactlyOnce() = runTest {
        seed(
            task(id = "flipped", importance = 1, sortOrder = 1024),
            task(id = "stays", importance = 2, sortOrder = 2048),
        )
        assertThat(dao.observeHome(DAY).first().map { it.id })
            .containsExactly("flipped", "stays").inOrder()

        dao.setStatus("flipped", status = "done", completedAt = T1, updatedAt = T1)

        val rows = dao.observeHome(DAY).first()
        assertThat(rows.filter { it.id == "flipped" }).hasSize(1)
        assertThat(rows.first { it.id == "flipped" }.status).isEqualTo("done")
        // 뒤집힌 행은 done 블록으로 옮겨간다 — importance 1 이어도 활성 뒤다.
        assertThat(rows.map { it.id }).containsExactly("stays", "flipped").inOrder()
    }

    @Test
    fun softDeletedRows_areHiddenFromEveryRead() = runTest {
        seed(
            task(id = "liveTop", status = "active", sortOrder = 1024),
            task(id = "deletedTop", status = "active", sortOrder = 2048, deletedAt = T1),
            task(id = "doneLive", status = "done", sortOrder = 3072),
            task(id = "doneDeleted", status = "done", sortOrder = 4096, deletedAt = T1),
            task(id = "archLive", status = "archived", sortOrder = 5120),
            task(id = "archDeleted", status = "archived", sortOrder = 6144, deletedAt = T1),
            task(id = "subLive", parentId = "liveTop", sortOrder = 1024),
            task(id = "subDeleted", parentId = "liveTop", sortOrder = 2048, deletedAt = T1),
        )

        assertThat(dao.getTask("liveTop")).isNotNull()
        assertThat(dao.getTask("deletedTop")).isNull()

        assertThat(dao.observeHome(DAY).first().map { it.id })
            .containsExactly("liveTop", "doneLive", "subLive").inOrder()
        assertThat(dao.observeArchived().first().map { it.id }).containsExactly("archLive")
        assertThat(dao.observeSubtasks("liveTop").first().map { it.id }).containsExactly("subLive")
    }

    @Test
    fun nextSortOrder_firstSiblingIs1024() = runTest {
        assertThat(dao.nextSortOrder(null)).isEqualTo(1024L)
    }

    @Test
    fun nextSortOrder_isMaxPlus1024_andIncludesSoftDeletedRows() = runTest {
        seed(
            task(id = "a", sortOrder = 1024),
            task(id = "b", sortOrder = 5000),
        )
        assertThat(dao.nextSortOrder(null)).isEqualTo(6024L)

        // MAX 가 소프트 삭제 행을 포함하는 것은 의도다 — 비워진 슬롯을 다시 발급하면 안 된다.
        dao.softDeleteWithSubtasks("b", deletedAt = T1, updatedAt = T1)
        assertThat(dao.nextSortOrder(null)).isEqualTo(6024L)
    }

    @Test
    fun nextSortOrder_scopesToTheRequestedSiblingGroup() = runTest {
        seed(
            task(id = "p", sortOrder = 1024),
            task(id = "c1", parentId = "p", sortOrder = 1024),
            task(id = "c2", parentId = "p", sortOrder = 2048),
        )

        assertThat(dao.nextSortOrder("p")).isEqualTo(3072L)
        assertThat(dao.nextSortOrder(null)).isEqualTo(2048L)
    }

    @Test
    fun setRemindAt_changesRemindAtAndUpdatedAtOnly_notEditedAt() = runTest {
        seed(task(id = "r", title = "keep me", memo = "keep memo", importance = 2, editedAt = E0))

        dao.setRemindAt("r", remindAt = T1, updatedAt = T1)

        val stamped = requireNotNull(dao.getTask("r"))
        assertThat(stamped.remindAt).isEqualTo(T1)
        assertThat(stamped.updatedAt).isEqualTo(T1)
        assertThat(stamped.editedAt).isEqualTo(E0)
        assertThat(stamped.title).isEqualTo("keep me")
        assertThat(stamped.memo).isEqualTo("keep memo")

        dao.setRemindAt("r", remindAt = null, updatedAt = E1)

        assertThat(requireNotNull(dao.getTask("r")).remindAt).isNull()
    }

    @Test
    fun observeRemindable_carriesSoftDeletedRows_unlikeEveryOtherRead() = runTest {
        seed(
            task(id = "live", remindAt = T1),
            task(id = "gone", remindAt = T1, deletedAt = T1),
            task(id = "none"),
        )

        // 삭제된 행의 알람을 취소하려면 그 행이 결과에 실려 와야 한다 — soft delete 가드의 예외.
        assertThat(dao.observeRemindable().first().map { it.id })
            .containsExactly("live", "gone")
        assertThat(dao.observeHome(DAY).first().map { it.id })
            .containsExactly("live", "none")
    }

    @Test
    fun softDelete_removesFromReads_butRowPhysicallyRemains() = runTest {
        seed(task(id = "x", importance = 1, sortOrder = 1024))
        assertThat(dao.getTask("x")).isNotNull()
        // 행이 먼저 보여야 아래 isEmpty() 가 엉뚱한 이유(예: 날짜 키 불일치)로 통과하지 않는다.
        assertThat(dao.observeHome(DAY).first().map { it.id }).containsExactly("x")

        dao.softDeleteWithSubtasks("x", deletedAt = T1, updatedAt = T1)

        assertThat(dao.getTask("x")).isNull()
        assertThat(dao.observeHome(DAY).first()).isEmpty()

        // 물리 잔존의 증거 — 하드 DELETE 였다면 MAX 가 0 으로 떨어져 1024 가 나온다.
        assertThat(dao.nextSortOrder(null)).isEqualTo(2048L)

        seed(task(id = "x", importance = 1, sortOrder = 1024, deletedAt = null))
        assertThat(dao.getTask("x")).isNotNull()
    }

    @Test
    fun updateDetails_updatesEditableFieldsAndStampsButPreservesTheRest() = runTest {
        seed(
            task(id = "p", sortOrder = 1024),
            task(
                id = "c",
                title = "old title",
                memo = "old memo",
                importance = 2,
                estimatedMinutes = 15,
                sourceExcerpt = "AI-EXCERPT",
                status = "done",
                parentId = "p",
                sortOrder = 4096,
                editedAt = null,
                createdAt = T0,
                updatedAt = T0,
            ),
        )

        dao.updateDetails(
            id = "c",
            title = "new title",
            memo = "new memo",
            estimatedMinutes = 99,
            editedAt = E1,
            updatedAt = T1,
        )

        val row = dao.getTask("c")!!
        assertThat(row.title).isEqualTo("new title")
        assertThat(row.memo).isEqualTo("new memo")
        assertThat(row.estimatedMinutes).isEqualTo(99)
        assertThat(row.editedAt).isEqualTo(E1)
        assertThat(row.updatedAt).isEqualTo(T1)
        assertThat(row.status).isEqualTo("done")
        assertThat(row.sourceExcerpt).isEqualTo("AI-EXCERPT")
        assertThat(row.parentId).isEqualTo("p")
        assertThat(row.sortOrder).isEqualTo(4096L)
        assertThat(row.createdAt).isEqualTo(T0)
    }

    /** importance 는 AI·서버가 쓰는 값이라 사용자 콘텐츠 편집이 덮어써서는 안 된다. */
    @Test
    fun updateDetails_preservesImportance() = runTest {
        seed(
            task(
                id = "imp",
                title = "old title",
                importance = 1,
                estimatedMinutes = 15,
                sortOrder = 1024,
            ),
        )

        dao.updateDetails(
            id = "imp",
            title = "new title",
            memo = "new memo",
            estimatedMinutes = 30,
            editedAt = E1,
            updatedAt = T1,
        )

        val row = dao.getTask("imp")!!
        assertThat(row.importance).isEqualTo(1)
        assertThat(row.title).isEqualTo("new title")
    }

    @Test
    fun updateTitle_changesTitleAndStampsOnly_preservingEveryOtherField() = runTest {
        seed(
            task(id = "p", sortOrder = 1024),
            task(
                id = "c",
                title = "old title",
                memo = "keep memo",
                importance = 2,
                estimatedMinutes = 45,
                sourceExcerpt = "AI-EXCERPT",
                status = "done",
                parentId = "p",
                sortOrder = 4096,
                editedAt = null,
                createdAt = T0,
                updatedAt = T0,
            ),
        )

        dao.updateTitle(id = "c", title = "renamed", editedAt = E1, updatedAt = T1)

        val row = dao.getTask("c")!!
        assertThat(row.title).isEqualTo("renamed")
        assertThat(row.editedAt).isEqualTo(E1)
        assertThat(row.updatedAt).isEqualTo(T1)
        assertThat(row.memo).isEqualTo("keep memo")
        assertThat(row.importance).isEqualTo(2)
        assertThat(row.estimatedMinutes).isEqualTo(45)
        assertThat(row.status).isEqualTo("done")
        assertThat(row.parentId).isEqualTo("p")
        assertThat(row.sortOrder).isEqualTo(4096L)
        assertThat(row.sourceExcerpt).isEqualTo("AI-EXCERPT")
        assertThat(row.createdAt).isEqualTo(T0)
    }

    /** AI 스냅샷 반영은 사용자 콘텐츠 편집이 아니라 `edited_at`(locked 판별 마커)을 찍지 않는다. */
    @Test
    fun updateSnapshot_rewritesContentPlanAndOrder_butKeepsTheEditMarkerStatusAndImportance() = runTest {
        seed(
            task(
                id = "s",
                title = "old title",
                memo = "old memo",
                importance = 1,
                estimatedMinutes = 30,
                remindAt = T0,
                status = "done",
                sortOrder = 1024,
                editedAt = E0,
                createdAt = T0,
                updatedAt = T0,
            ),
        )

        dao.updateSnapshot(
            id = "s",
            title = "new title",
            memo = "new memo",
            estimatedMinutes = 45,
            remindAt = E1,
            sortOrder = 4096,
            updatedAt = T1,
        )

        val row = dao.getTask("s")!!
        assertThat(row.title).isEqualTo("new title")
        assertThat(row.memo).isEqualTo("new memo")
        assertThat(row.estimatedMinutes).isEqualTo(45)
        assertThat(row.remindAt).isEqualTo(E1)
        assertThat(row.sortOrder).isEqualTo(4096L)
        assertThat(row.updatedAt).isEqualTo(T1)
        assertThat(row.editedAt).isEqualTo(E0)
        assertThat(row.status).isEqualTo("done")
        assertThat(row.importance).isEqualTo(1)
        assertThat(row.createdAt).isEqualTo(T0)
    }

    @Test
    fun setStatus_changesStatusCompletedAtAndUpdatedAt_notEditedAt() = runTest {
        seed(
            task(
                id = "s",
                title = "keep me",
                memo = "keep memo",
                importance = 2,
                status = "active",
                sortOrder = 1024,
                editedAt = E0,
                createdAt = T0,
                updatedAt = T0,
            ),
        )

        dao.setStatus("s", status = "done", completedAt = T1, updatedAt = T1)

        val row = dao.getTask("s")!!
        assertThat(row.status).isEqualTo("done")
        assertThat(row.completedAt).isEqualTo(T1)
        assertThat(row.updatedAt).isEqualTo(T1)
        // edited_at 은 사용자 콘텐츠 편집 마커라 라이프사이클 전환에는 찍히지 않는다.
        assertThat(row.editedAt).isEqualTo(E0)
        assertThat(row.title).isEqualTo("keep me")
        assertThat(row.memo).isEqualTo("keep memo")
        assertThat(row.importance).isEqualTo(2)
        assertThat(row.sortOrder).isEqualTo(1024L)
    }

    @Test
    fun observeSubtasks_returnsOnlyThatParentsLiveChildren_includingDone() = runTest {
        seed(
            task(id = "p1", sortOrder = 1024),
            task(id = "p2", sortOrder = 2048),
            task(id = "c1a", parentId = "p1", status = "active", sortOrder = 1024),
            task(id = "c1b", parentId = "p1", status = "done", sortOrder = 2048),
            task(id = "c1c", parentId = "p1", status = "active", sortOrder = 3072, deletedAt = T1),
            task(id = "c2a", parentId = "p2", status = "active", sortOrder = 1024),
        )

        val p1 = dao.observeSubtasks("p1").first().map { it.id }
        assertThat(p1).containsExactly("c1a", "c1b").inOrder()
        assertThat(p1).doesNotContain("c1c")
        assertThat(p1).doesNotContain("c2a")
    }

    @Test
    fun lastRecordDay_picksTheMaxDayStrictlyBeforeToday() = runTest {
        seed(
            task(id = "oldest", plannedFor = DAY_OLDEST, sortOrder = 1024),
            task(id = "prev", plannedFor = DAY_PREV, sortOrder = 2048),
            task(id = "old", plannedFor = DAY_OLD, sortOrder = 3072),
        )

        assertThat(dao.lastRecordDay(TODAY)).isEqualTo(DAY_PREV)
    }

    @Test
    fun lastRecordDay_ignoresTodayAndFutureRows() = runTest {
        seed(
            task(id = "past", plannedFor = DAY_OLD, sortOrder = 1024),
            task(id = "today", plannedFor = TODAY, sortOrder = 2048),
            task(id = "future", plannedFor = DAY_FUTURE, sortOrder = 3072),
        )

        assertThat(dao.lastRecordDay(TODAY)).isEqualTo(DAY_OLD)
    }

    @Test
    fun lastRecordDay_excludesArchivedRows() = runTest {
        seed(
            task(id = "liveOld", plannedFor = DAY_OLD, status = "active", sortOrder = 1024),
            task(id = "archivedPrev", plannedFor = DAY_PREV, status = "archived", sortOrder = 2048),
        )

        assertThat(dao.lastRecordDay(TODAY)).isEqualTo(DAY_OLD)
    }

    @Test
    fun lastRecordDay_excludesSoftDeletedRows() = runTest {
        seed(
            task(id = "liveOld", plannedFor = DAY_OLD, sortOrder = 1024),
            task(id = "deletedPrev", plannedFor = DAY_PREV, sortOrder = 2048, deletedAt = T1),
        )

        assertThat(dao.lastRecordDay(TODAY)).isEqualTo(DAY_OLD)
    }

    @Test
    fun lastRecordDay_excludesChildRows() = runTest {
        seed(
            task(id = "parent", plannedFor = DAY_OLD, sortOrder = 1024),
            task(id = "child", parentId = "parent", plannedFor = DAY_PREV, sortOrder = 1024),
        )

        assertThat(dao.lastRecordDay(TODAY)).isEqualTo(DAY_OLD)
    }

    @Test
    fun lastRecordDay_ignoresUnassignedRows() = runTest {
        seed(task(id = "unassigned", plannedFor = null, sortOrder = 1024))

        assertThat(dao.lastRecordDay(TODAY)).isNull()
    }

    @Test
    fun lastRecordDay_isNullOnAnEmptyTable() = runTest {
        assertThat(dao.lastRecordDay(TODAY)).isNull()
    }

    @Test
    fun lastRecordDay_isNullWhenOnlyTodaysRowsExist() = runTest {
        seed(
            task(id = "t1", plannedFor = TODAY, status = "active", sortOrder = 1024),
            task(id = "t2", plannedFor = TODAY, status = "done", sortOrder = 2048),
        )

        assertThat(dao.lastRecordDay(TODAY)).isNull()
    }

    @Test
    fun getTasksPlannedFor_returnsOnlyThatDaysTopLevelRows() = runTest {
        seed(
            task(id = "onDay", plannedFor = DAY_PREV, sortOrder = 1024),
            task(id = "otherDay", plannedFor = DAY_OLD, sortOrder = 2048),
            task(id = "unassigned", plannedFor = null, sortOrder = 3072),
            task(id = "child", parentId = "onDay", plannedFor = DAY_PREV, sortOrder = 1024),
        )

        val ids = dao.getTasksPlannedFor(DAY_PREV).map { it.id }

        assertThat(ids).containsExactly("onDay")
    }

    @Test
    fun getTasksPlannedFor_excludesArchivedAndSoftDeleted() = runTest {
        seed(
            task(id = "live", plannedFor = DAY_PREV, status = "active", sortOrder = 1024),
            task(id = "archived", plannedFor = DAY_PREV, status = "archived", sortOrder = 2048),
            task(
                id = "deleted",
                plannedFor = DAY_PREV,
                status = "active",
                sortOrder = 3072,
                deletedAt = T1,
            ),
        )

        val ids = dao.getTasksPlannedFor(DAY_PREV).map { it.id }

        assertThat(ids).containsExactly("live")
    }

    @Test
    fun getTasksPlannedFor_ordersByImportanceNullLastThenSortOrder() = runTest {
        seed(
            task(id = "iNull", plannedFor = DAY_PREV, importance = null, sortOrder = 1024),
            task(id = "i3", plannedFor = DAY_PREV, importance = 3, sortOrder = 1024),
            task(id = "i2b", plannedFor = DAY_PREV, importance = 2, sortOrder = 2048),
            task(id = "i2a", plannedFor = DAY_PREV, importance = 2, sortOrder = 1024),
            task(id = "i1", plannedFor = DAY_PREV, importance = 1, sortOrder = 1024),
        )

        val ids = dao.getTasksPlannedFor(DAY_PREV).map { it.id }

        assertThat(ids).containsExactly("i1", "i2a", "i2b", "i3", "iNull").inOrder()
    }

    @Test
    fun getTasksPlannedFor_includesDoneRows() = runTest {
        seed(
            task(id = "act", plannedFor = DAY_PREV, status = "active", sortOrder = 1024),
            task(id = "fin", plannedFor = DAY_PREV, status = "done", sortOrder = 2048),
        )

        assertThat(dao.getTasksPlannedFor(DAY_PREV).map { it.id })
            .containsExactly("act", "fin").inOrder()
    }

    @Test
    fun getTasksPlannedFor_isEmptyForADayWithNoRows() = runTest {
        seed(task(id = "elsewhere", plannedFor = DAY_OLD, sortOrder = 1024))

        assertThat(dao.getTasksPlannedFor(DAY_PREV)).isEmpty()
    }

    @Test
    fun archiveStaleActive_archivesPastActiveParents_preservingDayAndEditMarker() = runTest {
        seed(
            task(
                id = "stale",
                plannedFor = DAY_PREV,
                status = "active",
                sortOrder = 1024,
                editedAt = E0,
                updatedAt = T0,
            ),
        )

        dao.archiveStaleActive(today = TODAY, updatedAt = T1)

        val row = dao.getTask("stale")!!
        assertThat(row.status).isEqualTo("archived")
        assertThat(row.updatedAt).isEqualTo(T1)
        assertThat(row.editedAt).isEqualTo(E0)
        assertThat(row.plannedFor).isEqualTo(DAY_PREV)
        assertThat(dao.observeArchived().first().map { it.id }).containsExactly("stale")
    }

    @Test
    fun archiveStaleActive_leavesPastDoneRowsUntouched() = runTest {
        seed(
            task(
                id = "doneStale",
                plannedFor = DAY_PREV,
                status = "done",
                sortOrder = 1024,
                updatedAt = T0,
            ),
        )

        dao.archiveStaleActive(today = TODAY, updatedAt = T1)

        val row = dao.getTask("doneStale")!!
        assertThat(row.status).isEqualTo("done")
        assertThat(row.updatedAt).isEqualTo(T0)
    }

    @Test
    fun archiveStaleActive_leavesTodaysRowsUntouched() = runTest {
        seed(
            task(
                id = "todayActive",
                plannedFor = TODAY,
                status = "active",
                sortOrder = 1024,
                updatedAt = T0,
            ),
            task(
                id = "todayDone",
                plannedFor = TODAY,
                status = "done",
                sortOrder = 2048,
                updatedAt = T0,
            ),
        )

        dao.archiveStaleActive(today = TODAY, updatedAt = T1)

        assertThat(dao.getTask("todayActive")!!.status).isEqualTo("active")
        assertThat(dao.getTask("todayActive")!!.updatedAt).isEqualTo(T0)
        assertThat(dao.getTask("todayDone")!!.status).isEqualTo("done")
        assertThat(dao.observeHome(TODAY).first().map { it.id })
            .containsExactly("todayActive", "todayDone").inOrder()
    }

    @Test
    fun archiveStaleActive_leavesUnassignedRowsUntouched() = runTest {
        seed(
            task(
                id = "unassigned",
                plannedFor = null,
                status = "active",
                sortOrder = 1024,
                updatedAt = T0,
            ),
        )

        dao.archiveStaleActive(today = TODAY, updatedAt = T1)

        val row = dao.getTask("unassigned")!!
        assertThat(row.status).isEqualTo("active")
        assertThat(row.updatedAt).isEqualTo(T0)
    }

    @Test
    fun archiveStaleActive_doesNotTouchSoftDeletedRows() = runTest {
        seed(
            task(
                id = "gone",
                plannedFor = DAY_PREV,
                status = "active",
                sortOrder = 1024,
                updatedAt = T0,
                deletedAt = T0,
            ),
        )

        dao.archiveStaleActive(today = TODAY, updatedAt = T1)

        assertThat(rawColumn("gone", "status")).isEqualTo("active")
        assertThat(rawColumn("gone", "updated_at")).isEqualTo(T0)
        assertThat(dao.getTask("gone")).isNull()
        assertThat(dao.observeArchived().first()).isEmpty()
    }

    /**
     * 남겨진 자식이 화면에 새지 않는 이유: 자식은 부모 카드를 통해서만(인라인 펼침) 노출되므로
     * 부모가 보관함으로 빠지면 화면에서도 함께 사라진다.
     */
    @Test
    fun archiveStaleActive_leavesPastChildRowsActive_becauseTheQueryIsParentOnly() = runTest {
        seed(
            task(
                id = "parent",
                plannedFor = DAY_PREV,
                status = "active",
                sortOrder = 1024,
                updatedAt = T0,
            ),
            task(
                id = "child",
                parentId = "parent",
                plannedFor = DAY_PREV,
                status = "active",
                sortOrder = 1024,
                updatedAt = T0,
            ),
        )

        dao.archiveStaleActive(today = TODAY, updatedAt = T1)

        assertThat(dao.getTask("parent")!!.status).isEqualTo("archived")
        val child = dao.getTask("child")!!
        assertThat(child.status).isEqualTo("active")
        assertThat(child.updatedAt).isEqualTo(T0)
    }

    /**
     * 두 쿼리의 조건 동치성 — [TaskDao.getStaleActive] 가 보고한 id 집합은
     * [TaskDao.archiveStaleActive] 가 실제로 넘긴 집합과 정확히 같아야 하고, 한쪽 WHERE 절만
     * 바뀌면 호출부에서는 실패로 드러나지 않는다. 그래서 예측을 적어두지 않고 UPDATE 전후 물리
     * 상태의 차분과 대조한다. 픽스처는 조건 4항을 각각 어기는 행을 하나씩 깔아 어느 항이 풀려도
     * 집합이 갈라지게 한다.
     */
    @Test
    fun getStaleActive_returnsExactlyTheRowsArchiveStaleActiveArchives() = runTest {
        seed(
            task(id = "staleA", plannedFor = DAY_PREV, status = "active", sortOrder = 1024),
            task(id = "staleB", plannedFor = DAY_OLDEST, status = "active", sortOrder = 2048),
            task(id = "staleDone", plannedFor = DAY_PREV, status = "done", sortOrder = 3072),
            task(id = "staleArchived", plannedFor = DAY_PREV, status = "archived", sortOrder = 4096),
            task(id = "todayActive", plannedFor = TODAY, status = "active", sortOrder = 5120),
            task(id = "futureActive", plannedFor = DAY_FUTURE, status = "active", sortOrder = 6144),
            task(id = "unassigned", plannedFor = null, status = "active", sortOrder = 7168),
            task(
                id = "staleDeleted",
                plannedFor = DAY_PREV,
                status = "active",
                sortOrder = 8192,
                deletedAt = T0,
            ),
            task(
                id = "staleChild",
                parentId = "staleA",
                plannedFor = DAY_PREV,
                status = "active",
                sortOrder = 1024,
            ),
        )
        val allIds = listOf(
            "staleA", "staleB", "staleDone", "staleArchived", "todayActive",
            "futureActive", "unassigned", "staleDeleted", "staleChild",
        )

        val before = allIds.associateWith { rawColumn(it, "status") }
        val reported = dao.getStaleActive(TODAY).map { it.id }.toSet()
        dao.archiveStaleActive(today = TODAY, updatedAt = T1)
        val after = allIds.associateWith { rawColumn(it, "status") }
        val archived = allIds
            .filter { before[it] != "archived" && after[it] == "archived" }
            .toSet()

        assertThat(reported).isEqualTo(archived)
        // 양쪽이 빈 집합이어서 통과하는 vacuous green 방지.
        assertThat(reported).containsExactly("staleA", "staleB")
    }

    @Test
    fun getStaleActive_excludesSoftDeletedRows() = runTest {
        seed(
            task(id = "live", plannedFor = DAY_PREV, status = "active", sortOrder = 1024),
            task(
                id = "gone",
                plannedFor = DAY_PREV,
                status = "active",
                sortOrder = 2048,
                deletedAt = T0,
            ),
        )

        assertThat(dao.getStaleActive(TODAY).map { it.id }).containsExactly("live")
    }

    @Test
    fun getStaleActive_excludesChildRows() = runTest {
        seed(
            task(id = "parent", plannedFor = DAY_PREV, status = "active", sortOrder = 1024),
            task(
                id = "child",
                parentId = "parent",
                plannedFor = DAY_PREV,
                status = "active",
                sortOrder = 1024,
            ),
        )

        assertThat(dao.getStaleActive(TODAY).map { it.id }).containsExactly("parent")
    }

    @Test
    fun getStaleActive_excludesTodayFutureAndUnassignedRows() = runTest {
        seed(
            task(id = "past", plannedFor = DAY_PREV, status = "active", sortOrder = 1024),
            task(id = "today", plannedFor = TODAY, status = "active", sortOrder = 2048),
            task(id = "future", plannedFor = DAY_FUTURE, status = "active", sortOrder = 3072),
            task(id = "unassigned", plannedFor = null, status = "active", sortOrder = 4096),
        )

        assertThat(dao.getStaleActive(TODAY).map { it.id }).containsExactly("past")
    }

    @Test
    fun getStaleActive_excludesNonActiveRows() = runTest {
        seed(
            task(id = "active", plannedFor = DAY_PREV, status = "active", sortOrder = 1024),
            task(id = "done", plannedFor = DAY_PREV, status = "done", sortOrder = 2048),
            task(id = "archived", plannedFor = DAY_PREV, status = "archived", sortOrder = 3072),
        )

        assertThat(dao.getStaleActive(TODAY).map { it.id }).containsExactly("active")
    }

    @Test
    fun getStaleActive_doesNotMutateRows() = runTest {
        seed(
            task(
                id = "stale",
                plannedFor = DAY_PREV,
                status = "active",
                sortOrder = 1024,
                editedAt = E0,
                updatedAt = T0,
            ),
        )

        assertThat(dao.getStaleActive(TODAY)).hasSize(1)

        val row = dao.getTask("stale")!!
        assertThat(row.status).isEqualTo("active")
        assertThat(row.updatedAt).isEqualTo(T0)
        assertThat(row.editedAt).isEqualTo(E0)
    }

    @Test
    fun restore_setsActiveAndRestampsPlannedFor_keepingTheEditMarker() = runTest {
        seed(
            task(
                id = "arch",
                title = "keep me",
                memo = "keep memo",
                importance = 2,
                plannedFor = DAY_PREV,
                status = "archived",
                sortOrder = 4096,
                editedAt = E0,
                createdAt = T0,
                updatedAt = T0,
            ),
        )

        dao.restore("arch", plannedFor = TODAY, updatedAt = T1)

        val row = dao.getTask("arch")!!
        assertThat(row.status).isEqualTo("active")
        assertThat(row.plannedFor).isEqualTo(TODAY)
        assertThat(row.updatedAt).isEqualTo(T1)
        assertThat(row.editedAt).isEqualTo(E0)
        assertThat(row.title).isEqualTo("keep me")
        assertThat(row.memo).isEqualTo("keep memo")
        assertThat(row.importance).isEqualTo(2)
        assertThat(row.sortOrder).isEqualTo(4096L)
        assertThat(row.createdAt).isEqualTo(T0)
    }

    /**
     * 실제로 났던 버그의 재현: 상태만 뒤집으면(`setStatus`) `planned_for` 가 어제에 묶인 채라
     * 홈(오늘 정확 일치)에도 없고 보관함(더 이상 archived 아님)에도 없는 미아가 됐다.
     */
    @Test
    fun archivedByDailyReset_thenRestored_reappearsOnTodaysHome() = runTest {
        seed(task(id = "carried", plannedFor = DAY_PREV, status = "active", sortOrder = 1024))

        dao.archiveStaleActive(today = TODAY, updatedAt = T1)
        assertThat(dao.observeHome(TODAY).first()).isEmpty()
        assertThat(dao.observeArchived().first().map { it.id }).containsExactly("carried")

        dao.restore("carried", plannedFor = TODAY, updatedAt = T1)

        assertThat(dao.observeHome(TODAY).first().map { it.id }).containsExactly("carried")
        assertThat(dao.observeArchived().first()).isEmpty()
    }

    @Test
    fun restore_affectsOnlyTheTargetRow() = runTest {
        seed(
            task(id = "a", plannedFor = DAY_PREV, status = "archived", sortOrder = 1024),
            task(id = "b", plannedFor = DAY_PREV, status = "archived", sortOrder = 2048),
        )

        dao.restore("a", plannedFor = TODAY, updatedAt = T1)

        assertThat(dao.observeHome(TODAY).first().map { it.id }).containsExactly("a")
        assertThat(dao.observeArchived().first().map { it.id }).containsExactly("b")
        assertThat(dao.getTask("b")!!.plannedFor).isEqualTo(DAY_PREV)
    }

    /**
     * 계정 삭제 wipe 는 soft delete 원칙의 문서화된 예외 — 테이블을 물리적으로 비운다. 자기참조
     * `parent_id` FK 는 NO ACTION 이고 "부모는 하드 삭제되지 않는다"를 전제하므로, 부모를 자식보다
     * 먼저 심어 벌크 DELETE 가 훑는 순서를 제약에 가장 적대적인 쪽으로 만든다.
     */
    @Test
    fun deleteAll_removesEveryRowIncludingParentsWithChildrenAndSoftDeletedOnes() = runTest {
        seed(
            task(id = "p1", sortOrder = 1024),
            task(id = "p2", status = "done", sortOrder = 2048),
            task(id = "p3", status = "archived", sortOrder = 3072),
            task(id = "c1a", parentId = "p1", sortOrder = 1024),
            task(id = "c1b", parentId = "p1", sortOrder = 2048, deletedAt = T1),
            task(id = "c2a", parentId = "p2", sortOrder = 1024),
        )

        dao.deleteAll()

        assertThat(dao.observeHome(DAY).first()).isEmpty()
        assertThat(dao.observeArchived().first()).isEmpty()
        // 소프트 삭제가 아니라 물리 삭제임의 증거 — 할당기의 MAX 는 삭제 행까지 세기 때문이다.
        assertThat(dao.nextSortOrder(null)).isEqualTo(1024L)
        assertThat(dao.nextSortOrder("p1")).isEqualTo(1024L)
    }

    @Test
    fun addFocusedSeconds_addsToTheExistingTotal_ratherThanOverwritingIt() = runTest {
        seed(
            task(id = "f", focusedSeconds = 300, editedAt = E0, updatedAt = T0, sortOrder = 1024),
            task(id = "other", focusedSeconds = 300, sortOrder = 2048),
        )

        dao.addFocusedSeconds("f", seconds = 120, updatedAt = T1)
        dao.addFocusedSeconds("f", seconds = 45, updatedAt = T1)

        val row = dao.getTask("f")!!
        assertThat(row.focusedSeconds).isEqualTo(465)
        assertThat(row.updatedAt).isEqualTo(T1)
        assertThat(row.editedAt).isEqualTo(E0)
        assertThat(dao.getTask("other")!!.focusedSeconds).isEqualTo(300)
    }

    @Test
    fun addFocusedSeconds_accumulatesOnSubtaskRows() = runTest {
        seed(
            task(id = "p", sortOrder = 1024),
            task(id = "c", parentId = "p", sortOrder = 1024),
        )

        dao.addFocusedSeconds("c", seconds = 90, updatedAt = T1)

        assertThat(dao.getTask("c")!!.focusedSeconds).isEqualTo(90)
        assertThat(dao.getTask("p")!!.focusedSeconds).isEqualTo(0)
    }

    @Test
    fun setStatus_fillsCompletedAtOnDone_andClearsItWhenUnchecked() = runTest {
        seed(task(id = "t", sortOrder = 1024))

        dao.setStatus("t", status = "done", completedAt = T1, updatedAt = T1)
        assertThat(dao.getTask("t")!!.completedAt).isEqualTo(T1)

        dao.setStatus("t", status = "active", completedAt = null, updatedAt = T1)

        val row = dao.getTask("t")!!
        assertThat(row.status).isEqualTo("active")
        assertThat(row.completedAt).isNull()
    }

    @Test
    fun transitionStatusOfPlannedParent_returnsTheOriginalRowOnlyForARealTransition() = runTest {
        seed(task(id = "widget", estimatedMinutes = 45))

        val transitioned = dao.transitionStatusOfPlannedParent(
            id = "widget",
            day = DAY,
            from = "active",
            to = "done",
            completedAt = T1,
            updatedAt = T1,
        )
        val duplicate = dao.transitionStatusOfPlannedParent(
            id = "widget",
            day = DAY,
            from = "active",
            to = "done",
            completedAt = T1,
            updatedAt = T1,
        )

        assertThat(transitioned?.estimatedMinutes).isEqualTo(45)
        assertThat(dao.getTask("widget")?.status).isEqualTo("done")
        assertThat(duplicate).isNull()
    }

    @Test
    fun completeParentIfSubtasksDone_completesParent_whenLastSubtaskIsDone() = runTest {
        seed(
            task(id = "p", sortOrder = 1024),
            task(id = "s1", parentId = "p", status = "done", completedAt = T0, sortOrder = 1),
            task(id = "s2", parentId = "p", sortOrder = 2),
            // 삭제된 하위는 세지 않는다.
            task(id = "s3", parentId = "p", deletedAt = T0, sortOrder = 3),
        )
        dao.setStatus("s2", status = "done", completedAt = T1, updatedAt = T1)

        val changed = dao.completeParentIfSubtasksDone("s2", completedAt = T1, updatedAt = T1)

        assertThat(changed).isEqualTo(1)
        val parent = dao.getTask("p")!!
        assertThat(parent.status).isEqualTo("done")
        assertThat(parent.completedAt).isEqualTo(T1)
        assertThat(parent.updatedAt).isEqualTo(T1)
        assertThat(dao.parentIdOf("s2")).isEqualTo("p")
    }

    @Test
    fun completeParentIfSubtasksDone_leavesParent_whenSubtaskPendingOrRowIsParent() = runTest {
        seed(
            task(id = "p", sortOrder = 1024),
            task(id = "s1", parentId = "p", status = "done", completedAt = T0, sortOrder = 1),
            task(id = "s2", parentId = "p", sortOrder = 2),
            task(id = "q", status = "done", completedAt = T0, sortOrder = 2048),
            task(id = "q1", parentId = "q", status = "done", completedAt = T0, sortOrder = 1),
        )

        // 미완료 하위(s2)가 남아 있다.
        assertThat(dao.completeParentIfSubtasksDone("s1", completedAt = T1, updatedAt = T1)).isEqualTo(0)
        assertThat(dao.getTask("p")!!.status).isEqualTo("active")
        // 부모 행 자신은 parent_id 가 없어 대상이 없다.
        assertThat(dao.completeParentIfSubtasksDone("p", completedAt = T1, updatedAt = T1)).isEqualTo(0)
        assertThat(dao.parentIdOf("p")).isNull()
        // 이미 done 인 부모는 다시 찍지 않는다.
        assertThat(dao.completeParentIfSubtasksDone("q1", completedAt = T1, updatedAt = T1)).isEqualTo(0)
        assertThat(dao.getTask("q")!!.completedAt).isEqualTo(T0)
    }

    @Test
    fun restore_clearsCompletedAt() = runTest {
        seed(
            task(
                id = "arch",
                plannedFor = DAY_PREV,
                status = "archived",
                completedAt = T0,
                sortOrder = 1024,
            ),
        )

        dao.restore("arch", plannedFor = TODAY, updatedAt = T1)

        val row = dao.getTask("arch")!!
        assertThat(row.status).isEqualTo("active")
        assertThat(row.completedAt).isNull()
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
    fun softDeleteWithSubtasks_stampsParentAndChildrenInOneStatement() = runTest {
        seed(
            task(id = "p", sortOrder = 1024),
            task(id = "c1", parentId = "p", sortOrder = 1024),
            task(id = "c2", parentId = "p", sortOrder = 2048),
            task(id = "other", sortOrder = 2048),
        )

        dao.softDeleteWithSubtasks("p", deletedAt = T1, updatedAt = T1)

        // 화면에서 사라지는 것과 기기에서 지워지는 것이 같아야 서버가 자식 행에서 삭제를 읽는다.
        assertThat(rawColumn("c1", "deleted_at")).isEqualTo(T1)
        assertThat(rawColumn("c2", "deleted_at")).isEqualTo(T1)
        assertThat(rawColumn("p", "deleted_at")).isEqualTo(T1)
        assertThat(rawColumn("other", "deleted_at")).isNull()
    }

    @Test
    fun softDeleteWithSubtasks_leavesAnAlreadyDeletedChildAtItsOriginalStamp() = runTest {
        seed(
            task(id = "p", sortOrder = 1024),
            task(id = "c", parentId = "p", sortOrder = 1024, deletedAt = T0, updatedAt = T0),
        )

        dao.softDeleteWithSubtasks("p", deletedAt = T1, updatedAt = T1)

        // 먼저 보낸 tombstone 과 어긋나지 않도록 다시 스탬프하지 않는다.
        assertThat(rawColumn("c", "deleted_at")).isEqualTo(T0)
        assertThat(rawColumn("c", "updated_at")).isEqualTo(T0)
        assertThat(rawColumn("p", "deleted_at")).isEqualTo(T1)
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
