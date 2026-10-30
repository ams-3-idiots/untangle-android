package com.untangle.core.database

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val RESTORED_AT = "2026-06-02T09:00:00.000Z"

/**
 * soft delete 불변식과 그 읽기 예외([TaskDao.observeRemindable]), 부모·자식 동시 삭제, 유일한 하드 삭제
 * [TaskDao.deleteAll].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
internal class TaskDaoDeleteTest : TaskDaoTestBase() {

    @Test
    fun softDeletedRows_areHiddenFromEveryRead() = runTest {
        seed(
            task(id = "liveTop", status = "active", plannedFor = null, sortOrder = 1024),
            task(
                id = "deletedTop",
                status = "active",
                plannedFor = null,
                sortOrder = 2048,
                deletedAt = T1,
            ),
            task(
                id = "doneLive",
                status = "done",
                plannedFor = null,
                completedAt = TODAY_DONE_AT,
                sortOrder = 3072,
            ),
            task(
                id = "doneDeleted",
                status = "done",
                plannedFor = null,
                completedAt = TODAY_DONE_AT,
                sortOrder = 4096,
                deletedAt = T1,
            ),
            task(id = "archLive", status = "archived", sortOrder = 5120),
            task(id = "archDeleted", status = "archived", sortOrder = 6144, deletedAt = T1),
            task(id = "subLive", parentId = "liveTop", sortOrder = 1024),
            task(id = "subDeleted", parentId = "liveTop", sortOrder = 2048, deletedAt = T1),
        )

        assertThat(dao.getTask("liveTop")).isNotNull()
        assertThat(dao.getTask("deletedTop")).isNull()

        assertThat(dao.observeInbox(TODAY_START).first().map { it.id })
            .containsExactly("liveTop", "doneLive", "subLive").inOrder()
        assertThat(dao.observeSubtasks("liveTop").first().map { it.id }).containsExactly("subLive")
    }

    @Test
    fun observeRemindable_carriesSoftDeletedRows_unlikeEveryOtherRead() = runTest {
        seed(
            task(id = "live", remindAt = T1, plannedFor = null),
            task(id = "gone", remindAt = T1, plannedFor = null, deletedAt = T1),
            task(id = "none", plannedFor = null),
        )

        // 삭제된 행의 알람을 취소하려면 그 행이 결과에 실려 와야 한다 — soft delete 가드의 예외.
        assertThat(dao.observeRemindable().first().map { it.id })
            .containsExactly("live", "gone")
        assertThat(dao.observeInbox(TODAY_START).first().map { it.id })
            .containsExactly("live", "none")
    }

    @Test
    fun softDelete_removesFromReads_butRowPhysicallyRemains() = runTest {
        seed(task(id = "x", importance = 1, plannedFor = null, sortOrder = 1024))
        assertThat(dao.getTask("x")).isNotNull()
        // 행이 먼저 보여야 아래 isEmpty() 가 엉뚱한 이유(예: 날짜 키 불일치)로 통과하지 않는다.
        assertThat(dao.observeInbox(TODAY_START).first().map { it.id }).containsExactly("x")

        dao.softDeleteWithSubtasks("x", deletedAt = T1, updatedAt = T1)

        assertThat(dao.getTask("x")).isNull()
        assertThat(dao.observeInbox(TODAY_START).first()).isEmpty()

        // 물리 잔존의 증거 — 하드 DELETE 였다면 MAX 가 0 으로 떨어져 1024 가 나온다.
        assertThat(dao.nextSortOrder(null)).isEqualTo(2048L)

        seed(task(id = "x", importance = 1, plannedFor = null, sortOrder = 1024, deletedAt = null))
        assertThat(dao.getTask("x")).isNotNull()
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
    fun softDeleteActiveSubtasks_stampsDeletedAndUpdatedOnActiveSubtasks() = runTest {
        seed(
            task(id = "p", sortOrder = 1024),
            task(id = "c1", parentId = "p", sortOrder = 1024),
            task(id = "c2", parentId = "p", sortOrder = 2048),
            task(id = "c3", parentId = "p", sortOrder = 3072),
        )

        dao.softDeleteActiveSubtasks(listOf("c1", "c2"), deletedAt = T1, updatedAt = T1)

        assertThat(rawColumn("c1", "deleted_at")).isEqualTo(T1)
        assertThat(rawColumn("c1", "updated_at")).isEqualTo(T1)
        assertThat(rawColumn("c2", "deleted_at")).isEqualTo(T1)
        assertThat(rawColumn("c3", "deleted_at")).isNull()
        assertThat(rawColumn("p", "deleted_at")).isNull()
    }

    @Test
    fun softDeleteActiveSubtasks_leavesDoneDeletedAndTopLevelRowsUntouched() = runTest {
        seed(
            task(id = "p", sortOrder = 1024),
            task(id = "doneChild", parentId = "p", status = "done", completedAt = T0, sortOrder = 1024),
            task(id = "goneChild", parentId = "p", sortOrder = 2048, deletedAt = T0, updatedAt = T0),
        )

        dao.softDeleteActiveSubtasks(listOf("p", "doneChild", "goneChild"), deletedAt = T1, updatedAt = T1)

        assertThat(rawColumn("p", "deleted_at")).isNull()
        assertThat(rawColumn("doneChild", "deleted_at")).isNull()
        assertThat(rawColumn("goneChild", "deleted_at")).isEqualTo(T0)
        assertThat(rawColumn("goneChild", "updated_at")).isEqualTo(T0)
    }

    @Test
    fun softDeleteActiveSubtasks_keepsSubtasksOfAnInactiveOrDeletedParent() = runTest {
        seed(
            task(id = "doneParent", status = "done", completedAt = T0, sortOrder = 1024),
            task(id = "doneParentChild", parentId = "doneParent", sortOrder = 1024),
            task(id = "archivedParent", status = "archived", sortOrder = 2048),
            task(id = "archivedParentChild", parentId = "archivedParent", sortOrder = 1024),
            task(id = "goneParent", sortOrder = 3072, deletedAt = T0, updatedAt = T0),
            task(id = "goneParentChild", parentId = "goneParent", sortOrder = 1024),
        )

        dao.softDeleteActiveSubtasks(
            listOf("doneParentChild", "archivedParentChild", "goneParentChild"),
            deletedAt = T1,
            updatedAt = T1,
        )

        assertThat(rawColumn("doneParentChild", "deleted_at")).isNull()
        assertThat(rawColumn("archivedParentChild", "deleted_at")).isNull()
        assertThat(rawColumn("goneParentChild", "deleted_at")).isNull()
    }

    @Test
    fun restoreSoftDeleted_revivesOnlyTheRowsThatDeletionStamped() = runTest {
        seed(
            task(id = "p", sortOrder = 1024),
            task(id = "c1", parentId = "p", sortOrder = 1024),
            task(id = "c2", parentId = "p", sortOrder = 2048, deletedAt = T0, updatedAt = T0),
            task(id = "other", sortOrder = 2048, deletedAt = T0, updatedAt = T0),
        )
        dao.softDeleteWithSubtasks("p", deletedAt = T1, updatedAt = T1)

        dao.restoreSoftDeleted("p", deletedAt = T1, updatedAt = RESTORED_AT)

        assertThat(rawColumn("p", "deleted_at")).isNull()
        assertThat(rawColumn("c1", "deleted_at")).isNull()
        assertThat(rawColumn("c2", "deleted_at")).isEqualTo(T0)
        assertThat(rawColumn("c2", "updated_at")).isEqualTo(T0)
        assertThat(rawColumn("other", "deleted_at")).isEqualTo(T0)
    }

    @Test
    fun restoreSoftDeleted_stampsUpdatedAtAndLeavesEditedAt() = runTest {
        seed(task(id = "x", editedAt = T0, sortOrder = 1024))
        dao.softDeleteWithSubtasks("x", deletedAt = T1, updatedAt = T1)

        dao.restoreSoftDeleted("x", deletedAt = T1, updatedAt = RESTORED_AT)

        assertThat(rawColumn("x", "edited_at")).isEqualTo(T0)
        assertThat(rawColumn("x", "updated_at")).isEqualTo(RESTORED_AT)
        assertThat(dao.getTask("x")).isNotNull()
    }

    @Test
    fun restoreSoftDeleted_ignoresAStampFromAnotherDeletion() = runTest {
        seed(task(id = "x", sortOrder = 1024))
        dao.softDeleteWithSubtasks("x", deletedAt = T1, updatedAt = T1)

        dao.restoreSoftDeleted("x", deletedAt = T0, updatedAt = RESTORED_AT)

        assertThat(rawColumn("x", "deleted_at")).isEqualTo(T1)
        assertThat(rawColumn("x", "updated_at")).isEqualTo(T1)
    }

    /**
     * 계정 삭제 wipe 는 soft delete 원칙의 문서화된 예외 — 테이블을 물리적으로 비운다. 자기참조
     * `parent_id` FK 는 NO ACTION 이고 "부모는 하드 삭제되지 않는다"를 전제하므로, 부모를 자식보다
     * 먼저 심어 벌크 DELETE 가 훑는 순서를 제약에 가장 적대적인 쪽으로 만든다.
     */
    @Test
    fun deleteAll_removesEveryRowIncludingParentsWithChildrenAndSoftDeletedOnes() = runTest {
        seed(
            task(id = "p1", plannedFor = null, sortOrder = 1024),
            task(
                id = "p2",
                status = "done",
                plannedFor = null,
                completedAt = TODAY_DONE_AT,
                sortOrder = 2048,
            ),
            task(id = "p3", status = "archived", sortOrder = 3072),
            task(id = "c1a", parentId = "p1", sortOrder = 1024),
            task(id = "c1b", parentId = "p1", sortOrder = 2048, deletedAt = T1),
            task(id = "c2a", parentId = "p2", sortOrder = 1024),
        )
        // 삭제 전에 비어 있지 않아야 아래 isEmpty() 가 엉뚱한 이유로 통과하지 않는다.
        assertThat(dao.observeInbox(TODAY_START).first().map { it.id })
            .containsExactly("p1", "p2", "c1a", "c2a")

        dao.deleteAll()

        assertThat(dao.observeInbox(TODAY_START).first()).isEmpty()
        // 소프트 삭제가 아니라 물리 삭제임의 증거 — 할당기의 MAX 는 삭제 행까지 세기 때문이다.
        assertThat(dao.nextSortOrder(null)).isEqualTo(1024L)
        assertThat(dao.nextSortOrder("p1")).isEqualTo(1024L)
    }
}
