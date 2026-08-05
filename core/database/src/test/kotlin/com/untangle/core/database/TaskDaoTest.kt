package com.untangle.core.database

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.untangle.core.database.dao.TaskDao
import com.untangle.core.database.model.TaskEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// Robolectric 4.14.1은 SDK <= 35만 지원하는데 `compileSdk`는 36이라 sdk 고정 없이는 부팅하지 못한다.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TaskDaoTest {

    private lateinit var db: UntangleDatabase
    private lateinit var dao: TaskDao

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            UntangleDatabase::class.java,
        ).allowMainThreadQueries().build()
        dao = db.taskDao()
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

        // 픽스처 기본값이라 심어지는 행은 전부 *배정된* 상태다 — `planned_for IS NULL`로 두면
        // 날짜 스코프 읽기(정확 일치)에서 조용히 사라져 단언이 vacuous 해진다.
        const val DAY = "2026-06-01"
        const val TODAY = "2026-06-10"
        const val DAY_PREV = "2026-06-09"
        const val DAY_OLD = "2026-06-05"
        const val DAY_OLDEST = "2026-06-02"
        const val DAY_FUTURE = "2026-06-11"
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
    )

    /** FK 때문에 부모를 자식보다 먼저 넣어야 한다. */
    private suspend fun seed(vararg tasks: TaskEntity) = tasks.forEach { dao.upsert(it) }

    // 모든 DAO 읽기가 soft-deleted 행을 가리므로 "일괄 업데이트가 이 삭제 행을 건드리지 않았다"는
    // [TaskDao.getTask]로 표현할 수 없다(어느 쪽이든 null) — 물리 행을 우회로 읽는다.
    private fun rawColumn(id: String, column: String): String? =
        db.query("SELECT $column FROM tasks WHERE id = ?", arrayOf<Any?>(id)).use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }

    @Test
    fun observeActive_ordersByImportanceNullLastThenSortOrder() = runTest {
        // 최종 순서와 다른 순서로 넣어 ORDER BY 가 삽입 순서가 아님을 보인다.
        seed(
            task(id = "iNull", importance = null, sortOrder = 1024),
            task(id = "i3", importance = 3, sortOrder = 1024),
            task(id = "i2b", importance = 2, sortOrder = 2048),
            task(id = "i2a", importance = 2, sortOrder = 1024),
            task(id = "i1", importance = 1, sortOrder = 1024),
        )

        dao.observeActive(DAY).test {
            val ids = awaitItem().map { it.id }
            assertThat(ids).containsExactly("i1", "i2a", "i2b", "i3", "iNull").inOrder()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun observeActive_excludesChildrenDoneAndDeleted() = runTest {
        seed(
            task(id = "parent", importance = 1, sortOrder = 1024),
            task(id = "child", parentId = "parent", status = "active", sortOrder = 1024),
            task(id = "doneTop", status = "done", sortOrder = 2048),
            task(id = "deletedTop", status = "active", sortOrder = 3072, deletedAt = T1),
        )

        val ids = dao.observeActive(DAY).first().map { it.id }

        assertThat(ids).containsExactly("parent")
        assertThat(ids).containsNoneOf("child", "doneTop", "deletedTop")
    }

    // 위 두 테스트는 한 날짜만 심어 이 경계를 지나친다 — 부등호나 `OR planned_for IS NULL`로
    // 느슨해지면 여기서만 깨진다.
    @Test
    fun observeActiveAndDone_matchTheDayExactly_excludingOtherDaysAndUnassigned() = runTest {
        seed(
            task(id = "todayA", plannedFor = TODAY, status = "active", sortOrder = 1024),
            task(id = "todayD", plannedFor = TODAY, status = "done", sortOrder = 2048),
            task(id = "prevA", plannedFor = DAY_PREV, status = "active", sortOrder = 3072),
            task(id = "prevD", plannedFor = DAY_PREV, status = "done", sortOrder = 4096),
            task(id = "futureA", plannedFor = DAY_FUTURE, status = "active", sortOrder = 5120),
            task(id = "unassignedA", plannedFor = null, status = "active", sortOrder = 6144),
            task(id = "unassignedD", plannedFor = null, status = "done", sortOrder = 7168),
        )

        assertThat(dao.observeActive(TODAY).first().map { it.id }).containsExactly("todayA")
        assertThat(dao.observeDone(TODAY).first().map { it.id }).containsExactly("todayD")
        assertThat(dao.observeActive(DAY_PREV).first().map { it.id }).containsExactly("prevA")
        assertThat(dao.observeDone(DAY_PREV).first().map { it.id }).containsExactly("prevD")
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

        assertThat(dao.observeDone(DAY).first().map { it.id }).containsExactly("doneLive")
        assertThat(dao.observeArchived().first().map { it.id }).containsExactly("archLive")
        assertThat(dao.observeSubtasks().first().map { it.id }).containsExactly("subLive")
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

        dao.softDelete("b", deletedAt = T1, updatedAt = T1)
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
    fun softDelete_removesFromReads_butRowPhysicallyRemains() = runTest {
        seed(task(id = "x", importance = 1, sortOrder = 1024))
        assertThat(dao.getTask("x")).isNotNull()
        // 행이 먼저 *보여야* 아래 isEmpty() 가 엉뚱한 이유(날짜 키 불일치 등)로 통과하지 않는다.
        assertThat(dao.observeActive(DAY).first().map { it.id }).containsExactly("x")

        dao.softDelete("x", deletedAt = T1, updatedAt = T1)

        assertThat(dao.getTask("x")).isNull()
        assertThat(dao.observeActive(DAY).first()).isEmpty()

        // 물리 잔존의 증거: 하드 DELETE 였다면 MAX 가 0으로 떨어져 다음이 1024 가 된다.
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

    /** 상세 시트가 우선순위를 편집하지 않으므로 AI/서버가 쓴 값이 사용자 편집을 넘어 살아남아야 한다. */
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
        assertThat(row.title).isEqualTo("new title") // sanity: 업데이트가 실제로 돌았다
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

    @Test
    fun setStatus_changesStatusAndUpdatedAtOnly_notEditedAt() = runTest {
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

        dao.setStatus("s", status = "done", updatedAt = T1)

        val row = dao.getTask("s")!!
        assertThat(row.status).isEqualTo("done")
        assertThat(row.updatedAt).isEqualTo(T1)
        assertThat(row.editedAt).isEqualTo(E0)
        assertThat(row.title).isEqualTo("keep me")
        assertThat(row.memo).isEqualTo("keep memo")
        assertThat(row.importance).isEqualTo(2)
        assertThat(row.sortOrder).isEqualTo(1024L)
    }

    @Test
    fun observeSubtasks_overloadsDispatch_andIncludeDoneChildren() = runTest {
        seed(
            task(id = "p1", sortOrder = 1024),
            task(id = "p2", sortOrder = 2048),
            task(id = "c1a", parentId = "p1", status = "active", sortOrder = 1024),
            task(id = "c1b", parentId = "p1", status = "done", sortOrder = 2048),
            task(id = "c1c", parentId = "p1", status = "active", sortOrder = 3072, deletedAt = T1),
            task(id = "c2a", parentId = "p2", status = "active", sortOrder = 1024),
        )

        // "p1" < "p2" 라 p1 의 자식이 먼저 온다.
        dao.observeSubtasks().test {
            val ids = awaitItem().map { it.id }
            assertThat(ids).containsExactly("c1a", "c1b", "c2a").inOrder()
            cancelAndIgnoreRemainingEvents()
        }

        val p1 = dao.observeSubtasks("p1").first().map { it.id }
        assertThat(p1).containsExactly("c1a", "c1b").inOrder()
        assertThat(p1).doesNotContain("c1c")
        assertThat(p1).doesNotContain("c2a")
    }

    /** 삽입 순서가 아니라 MAX 임을 보이려고 날짜를 뒤섞고 정답([DAY_PREV])을 가운데에 둔다. */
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

    /** 미배정 행은 SQL NULL 비교라 `< :today` 를 결코 만족하지 않는다. */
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
    fun getTasksPlannedFor_includesDoneRows_unlikeObserveActive() = runTest {
        seed(
            task(id = "act", plannedFor = DAY_PREV, status = "active", sortOrder = 1024),
            task(id = "fin", plannedFor = DAY_PREV, status = "done", sortOrder = 2048),
        )

        assertThat(dao.getTasksPlannedFor(DAY_PREV).map { it.id })
            .containsExactly("act", "fin").inOrder()
        assertThat(dao.observeActive(DAY_PREV).first().map { it.id }).containsExactly("act")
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
        assertThat(dao.observeActive(TODAY).first().map { it.id }).containsExactly("todayActive")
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

    // 현재 동작 고정 — 자식은 부모 카드를 통해서만 노출되므로 부모가 보관되면 화면에서도 함께 사라진다.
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

    // 한쪽 WHERE 절만 바뀌면 "보고는 됐는데 보관은 안 된 행"이 생기고 호출부에서는 드러나지 않는다.
    // 그래서 예측을 적지 않고 UPDATE 전후 물리 상태의 차분과 대조하며, 픽스처는 조건 4항
    // (부모 전용·active·지난 날짜·미삭제)을 각각 어기는 행을 하나씩 깐다.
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

    // 실제로 났던 버그: 상태만 뒤집으면 `planned_for`가 어제에 묶인 채라 홈(오늘 정확 일치)에도
    // 보관함(더 이상 archived 아님)에도 없는 행이 된다.
    @Test
    fun archivedByDailyReset_thenRestored_reappearsOnTodaysHome() = runTest {
        seed(task(id = "carried", plannedFor = DAY_PREV, status = "active", sortOrder = 1024))

        dao.archiveStaleActive(today = TODAY, updatedAt = T1)
        assertThat(dao.observeActive(TODAY).first()).isEmpty()
        assertThat(dao.observeArchived().first().map { it.id }).containsExactly("carried")

        dao.restore("carried", plannedFor = TODAY, updatedAt = T1)

        assertThat(dao.observeActive(TODAY).first().map { it.id }).containsExactly("carried")
        assertThat(dao.observeArchived().first()).isEmpty()
    }

    @Test
    fun restore_affectsOnlyTheTargetRow() = runTest {
        seed(
            task(id = "a", plannedFor = DAY_PREV, status = "archived", sortOrder = 1024),
            task(id = "b", plannedFor = DAY_PREV, status = "archived", sortOrder = 2048),
        )

        dao.restore("a", plannedFor = TODAY, updatedAt = T1)

        assertThat(dao.observeActive(TODAY).first().map { it.id }).containsExactly("a")
        assertThat(dao.observeArchived().first().map { it.id }).containsExactly("b")
        assertThat(dao.getTask("b")!!.plannedFor).isEqualTo(DAY_PREV)
    }

    // "오늘 3개" 정원은 생성 경로에서만 강제되고 되돌리기는 의도된 예외다 — 하루 리셋이 어제
    // 미완료를 전부 보관하므로 되돌리기가 되살리는 주 경로다. 오늘 카드가 3을 넘는 상태는 정상이며
    // **넘친 목록을 발견해도 이 쿼리에 게이트를 끼우지 마라.**
    @Test
    fun restore_isExemptFromTheDailyCap_soTodayCanExceedThree() = runTest {
        seed(
            task(id = "t1", plannedFor = TODAY, status = "active", sortOrder = 1024),
            task(id = "t2", plannedFor = TODAY, status = "active", sortOrder = 2048),
            task(id = "t3", plannedFor = TODAY, status = "active", sortOrder = 3072),
            task(id = "carried", plannedFor = DAY_PREV, status = "archived", sortOrder = 4096),
        )
        assertThat(dao.observeActive(TODAY).first()).hasSize(3)

        dao.restore("carried", plannedFor = TODAY, updatedAt = T1)

        val restored = dao.getTask("carried")!!
        assertThat(restored.status).isEqualTo("active")
        assertThat(restored.plannedFor).isEqualTo(TODAY)
        assertThat(dao.observeActive(TODAY).first().map { it.id })
            .containsExactly("t1", "t2", "t3", "carried").inOrder()
        assertThat(dao.observeArchived().first()).isEmpty()
    }

    // 자기참조 `parent_id` FK 는 NO ACTION 이라 부모를 자식보다 **먼저** 심어 일괄 DELETE 가 훑는
    // 행 순서를 제약에 적대적인 쪽으로 만든다.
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

        assertThat(dao.observeActive(DAY).first()).isEmpty()
        assertThat(dao.observeDone(DAY).first()).isEmpty()
        assertThat(dao.observeArchived().first()).isEmpty()
        assertThat(dao.observeSubtasks().first()).isEmpty()
        // 물리 삭제임의 증거: getTask 는 deleted_at 을 거르므로 모든 행을 세는 할당기를 찔러 본다.
        assertThat(dao.nextSortOrder(null)).isEqualTo(1024L)
        assertThat(dao.nextSortOrder("p1")).isEqualTo(1024L)
    }
}
