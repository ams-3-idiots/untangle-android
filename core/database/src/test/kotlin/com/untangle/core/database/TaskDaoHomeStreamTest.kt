package com.untangle.core.database

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 홈이 읽는 스트림 — [TaskDao.observeHome] 의 정렬·날짜 일치·부모 경유 자식 선택과
 * [TaskDao.observeSubtasks].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
internal class TaskDaoHomeStreamTest : TaskDaoTestBase() {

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
}
