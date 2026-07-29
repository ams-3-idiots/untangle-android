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

/**
 * Behaviour lock for [TaskDao] against a real in-memory Room instance (Robolectric).
 *
 * These tests pin the module's offline-first contract invariants (issue #95 / #108 /
 * #141) as they exist today — the queries, the soft-delete guard, the gap `sort_order`
 * allocator, the timestamp discipline, and the `planned_for` day axis with its Revisit
 * trio. They are current-behaviour tests: if a query changes, a failure here is the
 * intended signal, not a bug in the test.
 *
 * Same package as the production code so the `internal` [UntangleDatabase] is reachable
 * (Kotlin `internal` is module-scoped; the unit-test source set is a friend of `main`).
 *
 * `@Config(sdk = [34])`: Robolectric 4.14.1 supports SDK <= 35, but the module's
 * `compileSdk` is 36 — booting the default (36) fails, so we pin the emulated SDK to 34
 * (per the build.gradle.kts note).
 */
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

    // ---- Fixtures ---------------------------------------------------------

    /**
     * Fixed ISO-8601 UTC ms literals (24 chars, lexicographic == chronological).
     * Fixed rather than [com.untangle.core.common.time.utcNowIsoMillis] so ordering /
     * stamp assertions are deterministic.
     */
    private companion object {
        const val T0 = "2026-01-01T00:00:00.000Z" // created/updated baseline
        const val T1 = "2026-06-01T12:00:00.000Z" // a later write time
        const val E1 = "2026-06-02T09:30:00.000Z" // an edit time
        const val E0 = "2026-02-02T02:02:02.000Z" // a pre-existing edit marker

        /**
         * `planned_for` day keys (`'YYYY-MM-DD'`, the logical day — issue #141). The fixture
         * defaults to [DAY] so every seeded row is *assigned*: the day filter is an exact
         * match, so rows left at `planned_for IS NULL` would silently vanish from every
         * day-scoped read and turn its assertions vacuous.
         */
        const val DAY = "2026-06-01"        // fixture default assignment day
        const val TODAY = "2026-06-10"      // Revisit reference day ("오늘")
        const val DAY_PREV = "2026-06-09"   // the day before TODAY
        const val DAY_OLD = "2026-06-05"    // an earlier day still
        const val DAY_OLDEST = "2026-06-02" // earlier again
        const val DAY_FUTURE = "2026-06-11" // after TODAY
    }

    /** Terse [TaskEntity] builder — only the axis under test needs to be spelled out. */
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

    /** Upsert in the given order (insert parents before children for the FK). */
    private suspend fun seed(vararg tasks: TaskEntity) = tasks.forEach { dao.upsert(it) }

    /**
     * Reads one column of the **physical** row, bypassing the DAO.
     *
     * Every DAO read hides soft-deleted rows, so "the bulk update left this deleted row
     * alone" cannot be expressed with [TaskDao.getTask] — it would return null either way.
     * Test-only escape hatch; production never queries around the DAO.
     */
    private fun rawColumn(id: String, column: String): String? =
        db.query("SELECT $column FROM tasks WHERE id = ?", arrayOf<Any?>(id)).use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }

    // ---- 1. observeActive: importance ordering + NULL-last + row guard ----

    @Test
    fun observeActive_ordersByImportanceNullLastThenSortOrder() = runTest {
        // Parents first (FK), inserted out of final order to prove ORDER BY, not insertion.
        seed(
            task(id = "iNull", importance = null, sortOrder = 1024),
            task(id = "i3", importance = 3, sortOrder = 1024),
            task(id = "i2b", importance = 2, sortOrder = 2048), // tie-break: later slot
            task(id = "i2a", importance = 2, sortOrder = 1024), // tie-break: earlier slot
            task(id = "i1", importance = 1, sortOrder = 1024),
        )

        dao.observeActive(DAY).test {
            val ids = awaitItem().map { it.id }
            // 1 -> 2(a before b by sort_order) -> 3 -> null last.
            assertThat(ids).containsExactly("i1", "i2a", "i2b", "i3", "iNull").inOrder()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun observeActive_excludesChildrenDoneAndDeleted() = runTest {
        seed(
            task(id = "parent", importance = 1, sortOrder = 1024),
            // child of parent (parent_id NOT NULL) -> excluded despite being active.
            task(id = "child", parentId = "parent", status = "active", sortOrder = 1024),
            // done top-level -> excluded by status filter.
            task(id = "doneTop", status = "done", sortOrder = 2048),
            // soft-deleted active top-level -> excluded by deleted_at guard.
            task(id = "deletedTop", status = "active", sortOrder = 3072, deletedAt = T1),
        )

        val ids = dao.observeActive(DAY).first().map { it.id }

        assertThat(ids).containsExactly("parent")
        assertThat(ids).containsNoneOf("child", "doneTop", "deletedTop")
    }

    /**
     * 홈의 날짜 축(#141) 그 자체 — `planned_for = :day` 는 **정확 일치**다. 다른 날에 배정된 행도,
     * 미배정(NULL) 행도 오늘 홈에는 오르지 않는다. 위 두 테스트는 한 날짜만 심어서 이 경계를 지나치므로
     * 여기서 별도로 못 박는다(부등호나 `OR planned_for IS NULL` 로 느슨해지면 여기서만 깨진다).
     */
    @Test
    fun observeActiveAndDone_matchTheDayExactly_excludingOtherDaysAndUnassigned() = runTest {
        seed(
            task(id = "todayA", plannedFor = TODAY, status = "active", sortOrder = 1024),
            task(id = "todayD", plannedFor = TODAY, status = "done", sortOrder = 2048),
            // 어제 배정분: 아직 정리되지 않았어도 오늘 홈에는 없다(Revisit 이 따로 다룬다).
            task(id = "prevA", plannedFor = DAY_PREV, status = "active", sortOrder = 3072),
            task(id = "prevD", plannedFor = DAY_PREV, status = "done", sortOrder = 4096),
            // 내일 배정분: 미래도 마찬가지로 오늘이 아니다.
            task(id = "futureA", plannedFor = DAY_FUTURE, status = "active", sortOrder = 5120),
            // 미배정: 축이 비어 있으면 어떤 날짜에도 걸리지 않는다.
            task(id = "unassignedA", plannedFor = null, status = "active", sortOrder = 6144),
            task(id = "unassignedD", plannedFor = null, status = "done", sortOrder = 7168),
        )

        assertThat(dao.observeActive(TODAY).first().map { it.id }).containsExactly("todayA")
        assertThat(dao.observeDone(TODAY).first().map { it.id }).containsExactly("todayD")
        // 대칭 확인: 같은 데이터를 어제 키로 읽으면 어제 것만 나온다(쿼리가 상수 날짜를 박지 않았다).
        assertThat(dao.observeActive(DAY_PREV).first().map { it.id }).containsExactly("prevA")
        assertThat(dao.observeDone(DAY_PREV).first().map { it.id }).containsExactly("prevD")
    }

    // ---- 2. deleted_at IS NULL guard across every read path ----------------

    @Test
    fun softDeletedRows_areHiddenFromEveryRead() = runTest {
        seed(
            // getTask targets
            task(id = "liveTop", status = "active", sortOrder = 1024),
            task(id = "deletedTop", status = "active", sortOrder = 2048, deletedAt = T1),
            // observeDone targets
            task(id = "doneLive", status = "done", sortOrder = 3072),
            task(id = "doneDeleted", status = "done", sortOrder = 4096, deletedAt = T1),
            // observeArchived targets
            task(id = "archLive", status = "archived", sortOrder = 5120),
            task(id = "archDeleted", status = "archived", sortOrder = 6144, deletedAt = T1),
            // observeSubtasks targets (children of liveTop)
            task(id = "subLive", parentId = "liveTop", sortOrder = 1024),
            task(id = "subDeleted", parentId = "liveTop", sortOrder = 2048, deletedAt = T1),
        )

        // getTask: single-row read honours the guard.
        assertThat(dao.getTask("liveTop")).isNotNull()
        assertThat(dao.getTask("deletedTop")).isNull()

        assertThat(dao.observeDone(DAY).first().map { it.id }).containsExactly("doneLive")
        assertThat(dao.observeArchived().first().map { it.id }).containsExactly("archLive")
        assertThat(dao.observeSubtasks().first().map { it.id }).containsExactly("subLive")
    }

    // ---- 3. nextSortOrder: gap allocation, no slot reuse, sibling scoping --

    @Test
    fun nextSortOrder_firstSiblingIs1024() = runTest {
        // COALESCE(MAX,0)+1024 with no rows == 1024.
        assertThat(dao.nextSortOrder(null)).isEqualTo(1024L)
    }

    @Test
    fun nextSortOrder_isMaxPlus1024_andIncludesSoftDeletedRows() = runTest {
        seed(
            task(id = "a", sortOrder = 1024),
            task(id = "b", sortOrder = 5000), // current MAX among top-level
        )
        assertThat(dao.nextSortOrder(null)).isEqualTo(6024L)

        // Soft-delete the MAX row: nextSortOrder must NOT reissue its freed slot,
        // because the MAX intentionally includes soft-deleted rows.
        dao.softDelete("b", deletedAt = T1, updatedAt = T1)
        assertThat(dao.nextSortOrder(null)).isEqualTo(6024L)
    }

    @Test
    fun nextSortOrder_scopesToTheRequestedSiblingGroup() = runTest {
        seed(
            task(id = "p", sortOrder = 1024),                    // top-level
            task(id = "c1", parentId = "p", sortOrder = 1024),   // p's children
            task(id = "c2", parentId = "p", sortOrder = 2048),
        )

        // Children of p -> MAX(1024,2048)+1024.
        assertThat(dao.nextSortOrder("p")).isEqualTo(3072L)
        // Top-level (parent_id IS NULL) sees only "p", unaffected by its children.
        assertThat(dao.nextSortOrder(null)).isEqualTo(2048L)
    }

    // ---- 4. softDelete: physically retained, but gone from reads ----------

    @Test
    fun softDelete_removesFromReads_butRowPhysicallyRemains() = runTest {
        seed(task(id = "x", importance = 1, sortOrder = 1024))
        assertThat(dao.getTask("x")).isNotNull() // sanity
        // Sanity for the list read too: the row must be *visible* first, otherwise the
        // isEmpty() below would pass for the wrong reason (e.g. a mismatched day key).
        assertThat(dao.observeActive(DAY).first().map { it.id }).containsExactly("x")

        dao.softDelete("x", deletedAt = T1, updatedAt = T1)

        // Gone from single and list reads (deleted_at guard).
        assertThat(dao.getTask("x")).isNull()
        assertThat(dao.observeActive(DAY).first()).isEmpty()

        // Physical-retention proof: nextSortOrder's MAX still sees the row's slot.
        // A hard DELETE would drop MAX to 0 -> next would be 1024; because the row is
        // only soft-deleted it still occupies 1024, so next is 2048 (slot not reissued).
        assertThat(dao.nextSortOrder(null)).isEqualTo(2048L)

        // The physical row can be revived in place via upsert on the same PK with a
        // cleared deleted_at (no PK conflict — same row updated, not a fresh insert).
        seed(task(id = "x", importance = 1, sortOrder = 1024, deletedAt = null))
        assertThat(dao.getTask("x")).isNotNull()
    }

    // ---- 5. updateDetails: partial edit, lifecycle fields preserved -------

    @Test
    fun updateDetails_updatesEditableFieldsAndStampsButPreservesTheRest() = runTest {
        seed(
            task(id = "p", sortOrder = 1024), // parent for the FK
            task(
                id = "c",
                title = "old title",
                memo = "old memo",
                importance = 2,
                estimatedMinutes = 15,
                sourceExcerpt = "AI-EXCERPT",
                status = "done",           // non-active to prove status is preserved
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
        // Edited fields changed.
        assertThat(row.title).isEqualTo("new title")
        assertThat(row.memo).isEqualTo("new memo")
        assertThat(row.estimatedMinutes).isEqualTo(99)
        // Both stamps set (this is a user content edit).
        assertThat(row.editedAt).isEqualTo(E1)
        assertThat(row.updatedAt).isEqualTo(T1)
        // Lifecycle / structural / provenance fields preserved.
        assertThat(row.status).isEqualTo("done")
        assertThat(row.sourceExcerpt).isEqualTo("AI-EXCERPT")
        assertThat(row.parentId).isEqualTo("p")
        assertThat(row.sortOrder).isEqualTo(4096L)
        assertThat(row.createdAt).isEqualTo(T0)
    }

    /**
     * Regression guard for #138: the detail sheet no longer edits 우선순위, so `updateDetails`
     * must leave the `importance` column completely alone — whatever the AI/server wrote
     * survives a user content edit (the column and the server contract are unchanged; only
     * the client-side edit path went away).
     */
    @Test
    fun updateDetails_preservesImportance() = runTest {
        seed(
            task(
                id = "imp",
                title = "old title",
                importance = 1, // HIGH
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
        assertThat(row.importance).isEqualTo(1) // untouched by the partial update
        assertThat(row.title).isEqualTo("new title") // sanity: the update did run
    }

    // ---- 5-A. updateTitle: title + stamps only -----------------------------

    /**
     * The narrow inline-rename write (#138): title + both stamps, nothing else. Everything
     * the caller did *not* hand over — memo / importance / estimate / lifecycle / structure —
     * must survive, which is the whole point of having it next to [TaskDao.updateDetails].
     */
    @Test
    fun updateTitle_changesTitleAndStampsOnly_preservingEveryOtherField() = runTest {
        seed(
            task(id = "p", sortOrder = 1024), // parent for the FK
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
        // User content edit -> both stamps (#95 규율).
        assertThat(row.editedAt).isEqualTo(E1)
        assertThat(row.updatedAt).isEqualTo(T1)
        // Everything else untouched.
        assertThat(row.memo).isEqualTo("keep memo")
        assertThat(row.importance).isEqualTo(2)
        assertThat(row.estimatedMinutes).isEqualTo(45)
        assertThat(row.status).isEqualTo("done")
        assertThat(row.parentId).isEqualTo("p")
        assertThat(row.sortOrder).isEqualTo(4096L)
        assertThat(row.sourceExcerpt).isEqualTo("AI-EXCERPT")
        assertThat(row.createdAt).isEqualTo(T0)
    }

    // ---- 6. setStatus: status + updated_at only, edited_at untouched ------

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
                editedAt = E0,       // pre-existing edit marker must survive
                createdAt = T0,
                updatedAt = T0,
            ),
        )

        dao.setStatus("s", status = "done", updatedAt = T1)

        val row = dao.getTask("s")!!
        assertThat(row.status).isEqualTo("done")
        assertThat(row.updatedAt).isEqualTo(T1)
        // A status flip is not a content edit — edited_at is untouched.
        assertThat(row.editedAt).isEqualTo(E0)
        // Content fields untouched.
        assertThat(row.title).isEqualTo("keep me")
        assertThat(row.memo).isEqualTo("keep memo")
        assertThat(row.importance).isEqualTo(2)
        assertThat(row.sortOrder).isEqualTo(1024L)
    }

    // ---- 7. observeSubtasks overloads + done children included ------------

    @Test
    fun observeSubtasks_overloadsDispatch_andIncludeDoneChildren() = runTest {
        seed(
            task(id = "p1", sortOrder = 1024),
            task(id = "p2", sortOrder = 2048),
            // p1's children: active, done (must be included), soft-deleted (excluded).
            task(id = "c1a", parentId = "p1", status = "active", sortOrder = 1024),
            task(id = "c1b", parentId = "p1", status = "done", sortOrder = 2048),
            task(id = "c1c", parentId = "p1", status = "active", sortOrder = 3072, deletedAt = T1),
            // p2's child.
            task(id = "c2a", parentId = "p2", status = "active", sortOrder = 1024),
        )

        // No-arg overload: every non-deleted child, ordered by (parent_id, sort_order).
        // "p1" < "p2" lexicographically, so p1's children come first.
        dao.observeSubtasks().test {
            val ids = awaitItem().map { it.id }
            assertThat(ids).containsExactly("c1a", "c1b", "c2a").inOrder()
            cancelAndIgnoreRemainingEvents()
        }

        // Single-parent overload: only p1's non-deleted children, in sort_order.
        val p1 = dao.observeSubtasks("p1").first().map { it.id }
        assertThat(p1).containsExactly("c1a", "c1b").inOrder() // done child c1b included
        assertThat(p1).doesNotContain("c1c") // soft-deleted excluded
        assertThat(p1).doesNotContain("c2a") // other parent excluded
    }

    // ---- 8. lastRecordDay: 되짚을 "마지막 활동일" 판정 (#141) --------------

    /**
     * "어제"는 달력상 하루 전이 아니라 **마지막으로 활동한 날**이다 — 며칠 쉬었다 돌아와도 그때의
     * 기록을 되짚는다. 삽입 순서가 아니라 MAX 임을 보이려고 날짜를 뒤섞어 넣는다(정답인 [DAY_PREV]
     * 를 가운데에).
     */
    @Test
    fun lastRecordDay_picksTheMaxDayStrictlyBeforeToday() = runTest {
        seed(
            task(id = "oldest", plannedFor = DAY_OLDEST, sortOrder = 1024),
            task(id = "prev", plannedFor = DAY_PREV, sortOrder = 2048),
            task(id = "old", plannedFor = DAY_OLD, sortOrder = 3072),
        )

        assertThat(dao.lastRecordDay(TODAY)).isEqualTo(DAY_PREV)
    }

    /** 오늘·미래 배정분은 후보가 아니다 — `planned_for < :today` 는 엄격 부등호. */
    @Test
    fun lastRecordDay_ignoresTodayAndFutureRows() = runTest {
        seed(
            task(id = "past", plannedFor = DAY_OLD, sortOrder = 1024),
            task(id = "today", plannedFor = TODAY, sortOrder = 2048),
            task(id = "future", plannedFor = DAY_FUTURE, sortOrder = 3072),
        )

        assertThat(dao.lastRecordDay(TODAY)).isEqualTo(DAY_OLD)
    }

    /**
     * 이미 정리된(archived) 날은 Revisit 을 되살리지 않는다 — 가장 최근 날의 행이 전부 archived 면
     * 그 날은 통째로 후보에서 빠지고 그 이전 날이 답이 된다.
     */
    @Test
    fun lastRecordDay_excludesArchivedRows() = runTest {
        seed(
            task(id = "liveOld", plannedFor = DAY_OLD, status = "active", sortOrder = 1024),
            task(id = "archivedPrev", plannedFor = DAY_PREV, status = "archived", sortOrder = 2048),
        )

        assertThat(dao.lastRecordDay(TODAY)).isEqualTo(DAY_OLD)
    }

    /** 소프트 삭제된 행도 같은 이유로 후보에서 빠진다(모듈 불변식). */
    @Test
    fun lastRecordDay_excludesSoftDeletedRows() = runTest {
        seed(
            task(id = "liveOld", plannedFor = DAY_OLD, sortOrder = 1024),
            task(id = "deletedPrev", plannedFor = DAY_PREV, sortOrder = 2048, deletedAt = T1),
        )

        assertThat(dao.lastRecordDay(TODAY)).isEqualTo(DAY_OLD)
    }

    /**
     * 하위작업 행은 후보가 아니다(`parent_id IS NULL`) — 하루의 기록 단위는 부모(카드)라, 자식이
     * 더 나중 날짜를 들고 있어도 그 날이 Revisit 으로 뜨지 않는다.
     */
    @Test
    fun lastRecordDay_excludesChildRows() = runTest {
        seed(
            task(id = "parent", plannedFor = DAY_OLD, sortOrder = 1024),
            task(id = "child", parentId = "parent", plannedFor = DAY_PREV, sortOrder = 1024),
        )

        assertThat(dao.lastRecordDay(TODAY)).isEqualTo(DAY_OLD)
    }

    /** 미배정(`planned_for IS NULL`) 행은 SQL NULL 비교라 `< :today` 를 결코 만족하지 않는다. */
    @Test
    fun lastRecordDay_ignoresUnassignedRows() = runTest {
        seed(task(id = "unassigned", plannedFor = null, sortOrder = 1024))

        assertThat(dao.lastRecordDay(TODAY)).isNull()
    }

    /** 첫 실행 사용자: 행이 없으면 `MAX` 는 NULL. */
    @Test
    fun lastRecordDay_isNullOnAnEmptyTable() = runTest {
        assertThat(dao.lastRecordDay(TODAY)).isNull()
    }

    /** 오늘 것만 있는 사용자에게도 되짚을 어제는 없다. */
    @Test
    fun lastRecordDay_isNullWhenOnlyTodaysRowsExist() = runTest {
        seed(
            task(id = "t1", plannedFor = TODAY, status = "active", sortOrder = 1024),
            task(id = "t2", plannedFor = TODAY, status = "done", sortOrder = 2048),
        )

        assertThat(dao.lastRecordDay(TODAY)).isNull()
    }

    // ---- 9. getTasksPlannedFor: 끝난 하루의 정적 스냅샷 (#141) -------------

    /** 그 날의 **부모 행만** — 다른 날짜·미배정·하위작업은 전부 빠진다. */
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

    /** archived(이미 정리됨)·소프트 삭제 행은 스냅샷에 없다 — [TaskDao.lastRecordDay] 와 같은 이유. */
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

    /** 홈과 동일한 정렬 축: importance 1→2→3, NULL 마지막, 동률은 `sort_order`. */
    @Test
    fun getTasksPlannedFor_ordersByImportanceNullLastThenSortOrder() = runTest {
        // 최종 순서와 다른 순서로 넣어 ORDER BY 가 삽입 순서가 아님을 보인다.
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

    /**
     * **done 행이 포함된다** — 끝난 하루의 기록은 "무엇을 해냈는지"가 핵심이라, active 만 보는
     * [TaskDao.observeActive] 와 여기서 의미가 갈린다. 같은 날에 같은 데이터를 두 쿼리로 읽어 차이를
     * 직접 대비시킨다.
     */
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

    /** 기록이 없는 날은 빈 리스트(널 아님) — 호출부가 분기 없이 렌더할 수 있다. */
    @Test
    fun getTasksPlannedFor_isEmptyForADayWithNoRows() = runTest {
        seed(task(id = "elsewhere", plannedFor = DAY_OLD, sortOrder = 1024))

        assertThat(dao.getTasksPlannedFor(DAY_PREV)).isEmpty()
    }

    // ---- 10. archiveStaleActive: Revisit 의 "지난 것 정리" (#141) ----------

    /**
     * 지난 날에 남은 active 부모는 보관으로 넘어간다. 라이프사이클 전환이라 `updated_at` 만 갱신하고
     * `edited_at`(AI locked 마커)은 그대로 두며, `planned_for` 도 보존한다 — 상태만 옮겨갈 뿐 행은
     * 여전히 그 날의 기록에 속한다.
     */
    @Test
    fun archiveStaleActive_archivesPastActiveParents_preservingDayAndEditMarker() = runTest {
        seed(
            task(
                id = "stale",
                plannedFor = DAY_PREV,
                status = "active",
                sortOrder = 1024,
                editedAt = E0, // pre-existing edit marker must survive
                updatedAt = T0,
            ),
        )

        dao.archiveStaleActive(today = TODAY, updatedAt = T1)

        val row = dao.getTask("stale")!!
        assertThat(row.status).isEqualTo("archived")
        assertThat(row.updatedAt).isEqualTo(T1)
        assertThat(row.editedAt).isEqualTo(E0)
        assertThat(row.plannedFor).isEqualTo(DAY_PREV)
        // 날짜 무관인 보관함에서 실제로 보이기 시작한다.
        assertThat(dao.observeArchived().first().map { it.id }).containsExactly("stale")
    }

    /** 지난 날의 done 행은 건드리지 않는다 — 끝낸 일은 그 날의 기록에 완료로 남는다. */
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
        assertThat(row.updatedAt).isEqualTo(T0) // 쓰기 자체가 일어나지 않았다
    }

    /** 오늘 배정분은 active·done 모두 무사하다(`planned_for < :today` 엄격 부등호). */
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
        // 오늘 홈은 리셋 후에도 그대로 서 있다.
        assertThat(dao.observeActive(TODAY).first().map { it.id }).containsExactly("todayActive")
    }

    /** 미배정 행은 SQL NULL 비교로 자연 제외 — "언젠가 할 일"이 하루 리셋에 쓸려가지 않는다. */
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

    /** 소프트 삭제된 지난 행은 갱신되지도, 보관함으로 되살아나지도 않는다(`deleted_at IS NULL` 가드). */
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

        // DAO 읽기는 소프트 삭제 행을 가리므로 물리 행을 직접 확인한다.
        assertThat(rawColumn("gone", "status")).isEqualTo("active")
        assertThat(rawColumn("gone", "updated_at")).isEqualTo(T0)
        // 부활도 없다.
        assertThat(dao.getTask("gone")).isNull()
        assertThat(dao.observeArchived().first()).isEmpty()
    }

    /**
     * 지난 날의 **하위작업 행은 보관되지 않는다** — 쿼리 범위가 `parent_id IS NULL`(부모 전용)이라
     * 부모가 archived 로 넘어가도 자식은 active 로 남는다. 현재 동작을 고정한 것이며, 자식은 부모
     * 카드를 통해서만 노출되므로(인라인 펼침) 부모가 보관함으로 빠지면 화면에서도 함께 사라진다.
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

    // ---- 10-A. getStaleActive: 보관될 행을 미리 집어낸다 --------------------

    /**
     * **두 쿼리의 조건 동치성** — 이 파일에서 가장 중요한 회귀 방지선이다.
     * [TaskDao.getStaleActive] 가 돌려준 id 집합은 [TaskDao.archiveStaleActive] 가 실제로
     * archived 로 넘긴 id 집합과 **정확히 같아야** 한다. 한쪽 WHERE 절만 바뀌면 "보고는 됐는데
     * 보관은 안 된 행" 또는 그 반대가 생기고, 그건 호출부에서 실패로 드러나지 않는다.
     *
     * 그래서 예측을 눈으로 적어두지 않고 **UPDATE 전후 물리 상태의 차분**과 대조한다(가정이 아니라
     * 실제로 바뀐 행). 픽스처는 조건 4항(부모 전용·active·지난 날짜·미삭제)을 각각 어기는 행을
     * 하나씩 깔아 어느 항이 풀려도 집합이 갈라지게 한다.
     */
    @Test
    fun getStaleActive_returnsExactlyTheRowsArchiveStaleActiveArchives() = runTest {
        seed(
            // 보관 대상: 지난 날짜에 남은 active 부모(서로 다른 과거 날짜 2건).
            task(id = "staleA", plannedFor = DAY_PREV, status = "active", sortOrder = 1024),
            task(id = "staleB", plannedFor = DAY_OLDEST, status = "active", sortOrder = 2048),
            // status 항 위반: 지난 날의 done / 이미 archived.
            task(id = "staleDone", plannedFor = DAY_PREV, status = "done", sortOrder = 3072),
            task(id = "staleArchived", plannedFor = DAY_PREV, status = "archived", sortOrder = 4096),
            // 날짜 항 위반: 오늘 / 미래 / 미배정.
            task(id = "todayActive", plannedFor = TODAY, status = "active", sortOrder = 5120),
            task(id = "futureActive", plannedFor = DAY_FUTURE, status = "active", sortOrder = 6144),
            task(id = "unassigned", plannedFor = null, status = "active", sortOrder = 7168),
            // deleted_at 항 위반: 지난 날의 소프트 삭제 행.
            task(
                id = "staleDeleted",
                plannedFor = DAY_PREV,
                status = "active",
                sortOrder = 8192,
                deletedAt = T0,
            ),
            // parent_id 항 위반: 지난 날의 하위작업(부모 뒤에 삽입 — FK).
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
        // 양쪽이 빈 집합이어서 통과하는 vacuous green 방지 — 픽스처가 실제로 대상을 담고 있다.
        assertThat(reported).containsExactly("staleA", "staleB")
    }

    /** 소프트 삭제 행은 보고되지 않는다 — 보관도 되지 않으므로(`deleted_at IS NULL` 가드). */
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

    /** 하위작업은 보고되지 않는다 — 쿼리 범위가 `parent_id IS NULL`(부모 전용)이다. */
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

    /** 오늘·미래 배정분은 보고되지 않는다(`planned_for < :today` 엄격 부등호). 미배정도 마찬가지. */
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

    /** done·archived 는 보고되지 않는다 — 하루 리셋이 옮기는 것은 아직 active 인 행뿐이다. */
    @Test
    fun getStaleActive_excludesNonActiveRows() = runTest {
        seed(
            task(id = "active", plannedFor = DAY_PREV, status = "active", sortOrder = 1024),
            task(id = "done", plannedFor = DAY_PREV, status = "done", sortOrder = 2048),
            task(id = "archived", plannedFor = DAY_PREV, status = "archived", sortOrder = 3072),
        )

        assertThat(dao.getStaleActive(TODAY).map { it.id }).containsExactly("active")
    }

    /** 조회만으로는 아무것도 바뀌지 않는다 — 보관은 [TaskDao.archiveStaleActive] 의 몫이다. */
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

    // ---- 11. restore: 보관함 되돌리기 = 상태 + 배정일을 함께 옮긴다 (#141) --

    /**
     * 되돌리기는 `status` 를 active 로 되돌리면서 **`planned_for` 를 넘겨받은 날짜로 다시 찍는다**.
     * [TaskDao.setStatus] 와 같은 라이프사이클 전환이므로 `edited_at`(AI locked 마커)은 건드리지 않고
     * `updated_at` 만 갱신한다.
     */
    @Test
    fun restore_setsActiveAndRestampsPlannedFor_keepingTheEditMarker() = runTest {
        seed(
            task(
                id = "arch",
                title = "keep me",
                memo = "keep memo",
                importance = 2,
                plannedFor = DAY_PREV, // 보관될 때 묶여 있던 지난 날짜
                status = "archived",
                sortOrder = 4096,
                editedAt = E0, // 사용자 편집 이력은 되돌리기로 사라지지 않는다
                createdAt = T0,
                updatedAt = T0,
            ),
        )

        dao.restore("arch", plannedFor = TODAY, updatedAt = T1)

        val row = dao.getTask("arch")!!
        assertThat(row.status).isEqualTo("active")
        assertThat(row.plannedFor).isEqualTo(TODAY) // 지난 날짜에 묶여 있지 않다
        assertThat(row.updatedAt).isEqualTo(T1)
        assertThat(row.editedAt).isEqualTo(E0) // 콘텐츠 편집이 아니다
        // 콘텐츠·구조 필드는 그대로.
        assertThat(row.title).isEqualTo("keep me")
        assertThat(row.memo).isEqualTo("keep memo")
        assertThat(row.importance).isEqualTo(2)
        assertThat(row.sortOrder).isEqualTo(4096L)
        assertThat(row.createdAt).isEqualTo(T0)
    }

    /**
     * **회귀 방지 — "되돌린 할 일이 미아가 되지 않는다"의 단일 증거.**
     *
     * 실제로 났던 버그를 그대로 재현한다: 어제 배정분이 하루 리셋으로 보관됐다가 되돌려졌을 때,
     * 상태만 뒤집으면(`setStatus`) `planned_for` 가 어제에 묶인 채라 홈(오늘 정확 일치)에도 없고
     * 보관함(더 이상 archived 아님)에도 없는 행이 됐다. [TaskDao.restore] 는 배정일을 함께 옮겨
     * 그 구멍을 막는다 — 마지막 `observeActive(TODAY)` 단언이 그 계약이다.
     */
    @Test
    fun archivedByDailyReset_thenRestored_reappearsOnTodaysHome() = runTest {
        seed(task(id = "carried", plannedFor = DAY_PREV, status = "active", sortOrder = 1024))

        // 1) 새벽 4시 하루 리셋: 어제 남은 active 가 보관으로.
        dao.archiveStaleActive(today = TODAY, updatedAt = T1)
        assertThat(dao.observeActive(TODAY).first()).isEmpty()
        assertThat(dao.observeArchived().first().map { it.id }).containsExactly("carried")

        // 2) 사용자가 보관함에서 되돌린다.
        dao.restore("carried", plannedFor = TODAY, updatedAt = T1)

        // 3) 오늘 홈에 다시 선다 — 그리고 보관함에서는 빠진다(양쪽에서 사라지던 것이 버그였다).
        assertThat(dao.observeActive(TODAY).first().map { it.id }).containsExactly("carried")
        assertThat(dao.observeArchived().first()).isEmpty()
    }

    /** 되돌리기는 지목한 행만 건드린다 — 다른 보관 행은 그대로 보관함에 남는다. */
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

    /**
     * **"오늘 3개" 정원은 생성 경로에서만 강제되고, 되돌리기는 의도된 예외다.**
     *
     * 하루 리셋(#141)이 어제 미완료를 전부 보관함으로 보내므로 되돌리기가 그것을 되살리는 주
     * 경로다. 여기에 상한을 걸면 "어제 못 한 일을 오늘 다시 하려는데 자리가 없다"는 막다른 길이
     * 생긴다. 그래서 이 쿼리는 개수를 세지 않으며, 그 결과 **오늘 카드가 3을 넘는 상태는 정상**
     * 이다 — 넘친 목록을 발견해도 이 쿼리에 게이트를 끼우지 마라.
     */
    @Test
    fun restore_isExemptFromTheDailyCap_soTodayCanExceedThree() = runTest {
        seed(
            task(id = "t1", plannedFor = TODAY, status = "active", sortOrder = 1024),
            task(id = "t2", plannedFor = TODAY, status = "active", sortOrder = 2048),
            task(id = "t3", plannedFor = TODAY, status = "active", sortOrder = 3072),
            // 어제 배정분이 하루 리셋으로 보관된 행 — 되돌리기의 주 대상.
            task(id = "carried", plannedFor = DAY_PREV, status = "archived", sortOrder = 4096),
        )
        // 오늘은 이미 정원(3개)에 닿아 있다.
        assertThat(dao.observeActive(TODAY).first()).hasSize(3)

        dao.restore("carried", plannedFor = TODAY, updatedAt = T1)

        // 되돌리기는 거절되지 않는다.
        val restored = dao.getTask("carried")!!
        assertThat(restored.status).isEqualTo("active")
        assertThat(restored.plannedFor).isEqualTo(TODAY)
        // 그 결과 홈 스트림 기준 오늘 최상위는 4개 — 쿼리는 정원을 모른다.
        assertThat(dao.observeActive(TODAY).first().map { it.id })
            .containsExactly("t1", "t2", "t3", "carried").inOrder()
        assertThat(dao.observeArchived().first()).isEmpty()
    }

    // ---- 12. deleteAll: account-deletion hard wipe (#150) ------------------

    /**
     * The account-deletion wipe must physically clear the table — including rows that a
     * soft delete would have kept — and must not trip the self-referencing `parent_id`
     * foreign key (declared NO ACTION on the assumption that parents are never
     * hard-deleted). Parents are seeded **before** their children so the row order the
     * bulk DELETE walks is the constraint-hostile one.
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

        assertThat(dao.observeActive(DAY).first()).isEmpty()
        assertThat(dao.observeDone(DAY).first()).isEmpty()
        assertThat(dao.observeArchived().first()).isEmpty()
        assertThat(dao.observeSubtasks().first()).isEmpty()
        // Physically gone, not soft-deleted: getTask() filters on deleted_at, so probe the
        // sort_order allocator instead — it counts every row, soft-deleted ones included.
        assertThat(dao.nextSortOrder(null)).isEqualTo(1024L)
        assertThat(dao.nextSortOrder("p1")).isEqualTo(1024L)
    }
}
