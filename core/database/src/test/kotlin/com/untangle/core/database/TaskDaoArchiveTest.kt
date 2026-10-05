package com.untangle.core.database

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 일일 리셋의 일괄 보관과 되돌리기 — [TaskDao.getStaleActive] · [TaskDao.archiveStaleActive] ·
 * [TaskDao.restore].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
internal class TaskDaoArchiveTest : TaskDaoTestBase() {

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
    fun restore_clearsPlannedTimeAndReleasesTheMark() = runTest {
        seed(task(id = "arch", plannedFor = DAY_PREV, status = "archived", plannedTime = "09:30"))
        markForRefetch("arch")

        dao.restore("arch", plannedFor = TODAY, updatedAt = T1)

        val row = dao.getTask("arch")!!
        assertThat(row.plannedFor).isEqualTo(TODAY)
        assertThat(row.plannedTime).isNull()
        assertThat(row.updatedAt).isEqualTo(T1)
        assertThat(dao.refetchMarkIds()).isEmpty()
    }

    @Test
    fun restore_thatChangesNothingKeepsTimeAndMark() = runTest {
        seed(task(id = "live", plannedFor = DAY_PREV, status = "active", plannedTime = "09:30"))
        markForRefetch("live")

        assertThat(dao.restore("live", plannedFor = TODAY, updatedAt = T1)).isEqualTo(0)

        val row = dao.getTask("live")!!
        assertThat(row.plannedFor).isEqualTo(DAY_PREV)
        assertThat(row.plannedTime).isEqualTo("09:30")
        assertThat(row.updatedAt).isEqualTo(T0)
        assertThat(dao.refetchMarkIds()).containsExactly("live")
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
    fun restore_reportsOnlyTheFirstActualArchivedParentTransition() = runTest {
        seed(task(id = "arch", plannedFor = DAY_PREV, status = "archived"))

        assertThat(dao.restore("arch", TODAY, T1)).isEqualTo(1)
        assertThat(dao.restore("arch", DAY_FUTURE, E1)).isEqualTo(0)
        assertThat(dao.getTask("arch")!!.plannedFor).isEqualTo(TODAY)
        assertThat(dao.getTask("arch")!!.updatedAt).isEqualTo(T1)
    }

    @Test
    fun restore_ignoresMissingDeletedActiveDoneAndChildRows() = runTest {
        seed(
            task(id = "parent", status = "active"),
            task(id = "done", status = "done", completedAt = T0),
            task(id = "deleted", status = "archived", deletedAt = T0),
            task(id = "child", parentId = "parent", status = "archived"),
        )

        listOf("missing", "deleted", "parent", "done", "child").forEach { id ->
            assertThat(dao.restore(id, TODAY, T1)).isEqualTo(0)
        }
        assertThat(dao.getTask("parent")!!.plannedFor).isEqualTo(DAY)
        assertThat(dao.getTask("done")!!.completedAt).isEqualTo(T0)
        assertThat(dao.getTask("child")!!.status).isEqualTo("archived")
    }
}
