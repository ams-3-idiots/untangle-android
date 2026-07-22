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
 * These tests pin the module's offline-first contract invariants (issue #95 / #108) as
 * they exist today — the queries, the soft-delete guard, the gap `sort_order` allocator
 * and the timestamp discipline. They are current-behaviour tests: if a query changes,
 * a failure here is the intended signal, not a bug in the test.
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
        sortOrder = sortOrder,
        editedAt = editedAt,
        createdAt = createdAt,
        updatedAt = updatedAt,
        deletedAt = deletedAt,
    )

    /** Upsert in the given order (insert parents before children for the FK). */
    private suspend fun seed(vararg tasks: TaskEntity) = tasks.forEach { dao.upsert(it) }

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

        dao.observeActive().test {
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

        val ids = dao.observeActive().first().map { it.id }

        assertThat(ids).containsExactly("parent")
        assertThat(ids).containsNoneOf("child", "doneTop", "deletedTop")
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

        assertThat(dao.observeDone().first().map { it.id }).containsExactly("doneLive")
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

        dao.softDelete("x", deletedAt = T1, updatedAt = T1)

        // Gone from single and list reads (deleted_at guard).
        assertThat(dao.getTask("x")).isNull()
        assertThat(dao.observeActive().first()).isEmpty()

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

    // ---- 8. deleteAll: account-deletion hard wipe (#150) ------------------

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

        assertThat(dao.observeActive().first()).isEmpty()
        assertThat(dao.observeDone().first()).isEmpty()
        assertThat(dao.observeArchived().first()).isEmpty()
        assertThat(dao.observeSubtasks().first()).isEmpty()
        // Physically gone, not soft-deleted: getTask() filters on deleted_at, so probe the
        // sort_order allocator instead — it counts every row, soft-deleted ones included.
        assertThat(dao.nextSortOrder(null)).isEqualTo(1024L)
        assertThat(dao.nextSortOrder("p1")).isEqualTo(1024L)
    }
}
