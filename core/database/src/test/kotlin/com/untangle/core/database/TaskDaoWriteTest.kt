package com.untangle.core.database

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 한 행을 쓰는 문장 — [TaskDao.nextSortOrder] 슬롯 발급과 부분 update 가 무엇을 보존하는가
 * (`edited_at`·`importance`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
internal class TaskDaoWriteTest : TaskDaoTestBase() {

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
    fun reorder_redistributesOwnSlots_andWritesOnlyMovedRows() = runTest {
        seed(
            task(id = "a", sortOrder = 1024, updatedAt = T0),
            task(id = "dated", sortOrder = 2048, updatedAt = T0),
            task(id = "b", sortOrder = 3072, updatedAt = T0),
            task(id = "c", sortOrder = 4096, updatedAt = T0),
        )

        dao.reorder(listOf("a", "c", "b"), updatedAt = T1)

        assertThat(dao.getTask("a")!!.sortOrder).isEqualTo(1024L)
        assertThat(dao.getTask("a")!!.updatedAt).isEqualTo(T0)
        assertThat(dao.getTask("c")!!.sortOrder).isEqualTo(3072L)
        assertThat(dao.getTask("b")!!.sortOrder).isEqualTo(4096L)
        assertThat(dao.getTask("b")!!.updatedAt).isEqualTo(T1)
        // 목록에 없던 형제는 제자리다.
        assertThat(dao.getTask("dated")!!.sortOrder).isEqualTo(2048L)
    }

    @Test
    fun reorder_equalSlots_areSpreadSoTheNewOrderSticks() = runTest {
        seed(task(id = "a", sortOrder = 1024, updatedAt = T0), task(id = "b", sortOrder = 1024, updatedAt = T0))

        dao.reorder(listOf("b", "a"), updatedAt = T1)

        assertThat(dao.getTask("b")!!.sortOrder).isEqualTo(1024L)
        assertThat(dao.getTask("a")!!.sortOrder).isEqualTo(1025L)
        assertThat(dao.getTask("a")!!.updatedAt).isEqualTo(T1)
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
    fun updateSnapshot_rewritesContentAndPlan_butKeepsOrderEditMarkerStatusAndImportance() = runTest {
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
            updatedAt = T1,
        )

        val row = dao.getTask("s")!!
        assertThat(row.title).isEqualTo("new title")
        assertThat(row.memo).isEqualTo("new memo")
        assertThat(row.estimatedMinutes).isEqualTo(45)
        assertThat(row.remindAt).isEqualTo(E1)
        assertThat(row.sortOrder).isEqualTo(1024L)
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
    fun setEstimatedMinutes_stampsEditedAtAndUpdatedAt_andKeepsTheRest() = runTest {
        seed(task(id = "m", title = "keep me", memo = "keep memo", estimatedMinutes = 30, remindAt = T0, editedAt = E0))

        dao.setEstimatedMinutes("m", estimatedMinutes = 90, editedAt = E1, updatedAt = T1)

        val written = requireNotNull(dao.getTask("m"))
        assertThat(written.estimatedMinutes).isEqualTo(90)
        assertThat(written.editedAt).isEqualTo(E1)
        assertThat(written.updatedAt).isEqualTo(T1)
        assertThat(written.title).isEqualTo("keep me")
        assertThat(written.memo).isEqualTo("keep memo")
        assertThat(written.remindAt).isEqualTo(T0)

        dao.setEstimatedMinutes("m", estimatedMinutes = null, editedAt = T1, updatedAt = T1)

        assertThat(requireNotNull(dao.getTask("m")).estimatedMinutes).isNull()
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
    fun transitionStatusOfPlannedParent_returnsTheOriginalRowOnlyForARealTransition() = runTest {
        seed(task(id = "widget", estimatedMinutes = 45))

        val transitioned = dao.transitionStatusOfPlannedParent(
            id = "widget",
            day = DAY,
            from = "active",
            to = "done",
            completedAt = T1,
            updatedAt = T1,
            newEventId = ::newEventId,
        )
        val duplicate = dao.transitionStatusOfPlannedParent(
            id = "widget",
            day = DAY,
            from = "active",
            to = "done",
            completedAt = T1,
            updatedAt = T1,
            newEventId = ::newEventId,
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
    fun insertIfAbsent_reportsNewRowsWithoutOverwritingExistingOrDeletedRows() = runTest {
        val original = task(id = "new", title = "original")
        assertThat(dao.insertIfAbsent(original)).isNotEqualTo(-1L)
        assertThat(dao.insertIfAbsent(original.copy(title = "replacement"))).isEqualTo(-1L)
        assertThat(dao.getTask("new")!!.title).isEqualTo("original")

        seed(task(id = "deleted", deletedAt = T0))
        assertThat(dao.insertIfAbsent(task(id = "deleted"))).isEqualTo(-1L)
        assertThat(dao.getTask("deleted")).isNull()
    }
}
