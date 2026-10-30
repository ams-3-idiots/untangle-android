package com.untangle.core.database

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Inbox가 읽는 스트림 — [TaskDao.observeInbox] 의 정렬·날짜 없는 부모와 완료 하한 이후의 done 선택·부모 경유
 * 자식 선택과 [TaskDao.observeSubtasks].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
internal class TaskDaoInboxStreamTest : TaskDaoTestBase() {

    @Test
    fun observeInbox_ordersActiveByImportanceNullLastThenSortOrder_thenDoneBySortOrderOnly() = runTest {
        seed(
            task(id = "iNull", importance = null, plannedFor = null, sortOrder = 1024),
            task(id = "i3", importance = 3, plannedFor = null, sortOrder = 1024),
            task(id = "i2b", importance = 2, plannedFor = null, sortOrder = 2048),
            task(id = "i2a", importance = 2, plannedFor = null, sortOrder = 1024),
            task(id = "i1", importance = 1, plannedFor = null, sortOrder = 1024),
            // done 행의 importance 를 sort_order 와 어긋나게 둔다 — done 블록이 importance 를
            // 따르면 여기서 갈라진다.
            task(
                id = "dHigh",
                importance = 1,
                status = "done",
                plannedFor = null,
                completedAt = TODAY_DONE_AT,
                sortOrder = 2048,
            ),
            task(
                id = "dLow",
                importance = 3,
                status = "done",
                plannedFor = null,
                completedAt = TODAY_DONE_AT,
                sortOrder = 1024,
            ),
            task(
                id = "dNull",
                importance = null,
                status = "done",
                plannedFor = null,
                completedAt = TODAY_DONE_AT,
                sortOrder = 3072,
            ),
        )

        assertThat(dao.observeInbox(TODAY_START).first().map { it.id })
            .containsExactly("i1", "i2a", "i2b", "i3", "iNull", "dLow", "dHigh", "dNull")
            .inOrder()
    }

    @Test
    fun observeInbox_appendsChildrenAfterAllParents_inSortOrderOnly() = runTest {
        // 자식의 날짜를 일부러 섞는다 — 자식에 날짜 필터가 있으면 여기서 빠진다.
        seed(
            task(id = "pA", importance = 2, plannedFor = null, sortOrder = 1024),
            task(id = "pB", importance = 1, plannedFor = null, sortOrder = 2048),
            task(
                id = "pD",
                status = "done",
                plannedFor = null,
                completedAt = TODAY_DONE_AT,
                sortOrder = 3072,
            ),
            task(
                id = "cA1",
                parentId = "pA",
                importance = 1,
                status = "done",
                plannedFor = DAY_PREV,
                sortOrder = 3072,
            ),
            task(id = "cA2", parentId = "pA", importance = null, plannedFor = null, sortOrder = 1024),
            task(id = "cB1", parentId = "pB", importance = 3, plannedFor = TODAY, sortOrder = 2048),
            task(
                id = "cD1",
                parentId = "pD",
                importance = 2,
                status = "done",
                plannedFor = DAY_PREV,
                sortOrder = 4096,
            ),
        )

        assertThat(dao.observeInbox(TODAY_START).first().map { it.id })
            .containsExactly("pB", "pA", "pD", "cA2", "cB1", "cA1", "cD1")
            .inOrder()
    }

    @Test
    fun observeInbox_excludesDeletedChildren_andChildrenOfParentsOutsideTheFilter() = runTest {
        seed(
            task(id = "live", plannedFor = null, sortOrder = 1024),
            task(id = "dated", plannedFor = TODAY, sortOrder = 2048),
            task(id = "archived", plannedFor = null, status = "archived", sortOrder = 3072),
            task(id = "deletedParent", plannedFor = null, sortOrder = 4096, deletedAt = T1),
            // 어제 완료한 날짜 없는 done — 바깥 부모 조건과 서브쿼리 조건이 같다는 잠금이다.
            task(
                id = "staleDone",
                plannedFor = null,
                status = "done",
                completedAt = "2026-06-09T23:59:59.999Z",
                sortOrder = 5120,
            ),
            task(id = "liveChild", parentId = "live", plannedFor = null, sortOrder = 1024),
            task(
                id = "deletedChild",
                parentId = "live",
                plannedFor = null,
                sortOrder = 2048,
                deletedAt = T1,
            ),
            task(id = "datedChild", parentId = "dated", plannedFor = null, sortOrder = 1024),
            task(id = "archivedChild", parentId = "archived", plannedFor = null, sortOrder = 1024),
            task(
                id = "deletedParentChild",
                parentId = "deletedParent",
                plannedFor = null,
                sortOrder = 1024,
            ),
            task(id = "staleDoneChild", parentId = "staleDone", plannedFor = null, sortOrder = 1024),
        )

        assertThat(dao.observeInbox(TODAY_START).first().map { it.id })
            .containsExactly("live", "liveChild")
            .inOrder()
    }

    /** 이 쿼리가 막는 결함의 직접 표현 — 한 행이 active·done 두 리스트에 동시에 나타날 수 없다. */

    @Test
    fun observeInbox_yieldsEveryRowExactlyOnce() = runTest {
        seed(
            task(id = "a1", importance = 1, plannedFor = null, sortOrder = 1024),
            task(id = "a2", importance = null, plannedFor = null, sortOrder = 2048),
            task(
                id = "d1",
                status = "done",
                plannedFor = null,
                completedAt = TODAY_DONE_AT,
                sortOrder = 3072,
            ),
            task(
                id = "d2",
                importance = 2,
                status = "done",
                plannedFor = null,
                completedAt = TODAY_DONE_AT,
                sortOrder = 4096,
            ),
        )

        val ids = dao.observeInbox(TODAY_START).first().map { it.id }

        assertThat(ids).hasSize(ids.toSet().size)
        assertThat(ids).containsExactly("a1", "a2", "d1", "d2")
    }

    @Test
    fun observeInbox_readsUndatedParents_notDatedOnesEvenForToday() = runTest {
        seed(
            task(id = "undated", plannedFor = null, status = "active", sortOrder = 1024),
            task(id = "todayA", plannedFor = TODAY, status = "active", sortOrder = 2048),
            task(
                id = "todayD",
                plannedFor = TODAY,
                status = "done",
                completedAt = TODAY_DONE_AT,
                sortOrder = 3072,
            ),
            task(id = "prevA", plannedFor = DAY_PREV, status = "active", sortOrder = 4096),
            task(
                id = "prevD",
                plannedFor = DAY_PREV,
                status = "done",
                completedAt = TODAY_DONE_AT,
                sortOrder = 5120,
            ),
            task(id = "futureA", plannedFor = DAY_FUTURE, status = "active", sortOrder = 6144),
            task(
                id = "futureD",
                plannedFor = DAY_FUTURE,
                status = "done",
                completedAt = TODAY_DONE_AT,
                sortOrder = 7168,
            ),
            task(id = "archived", plannedFor = null, status = "archived", sortOrder = 8192),
            task(
                id = "deleted",
                plannedFor = null,
                status = "active",
                sortOrder = 9216,
                deletedAt = T1,
            ),
        )

        assertThat(dao.observeInbox(TODAY_START).first().map { it.id }).containsExactly("undated")
    }

    @Test
    fun observeInbox_readsDoneParentsCompletedSinceTheLowerBound_withoutAnUpperBound() = runTest {
        seed(
            task(
                id = "atBound",
                plannedFor = null,
                status = "done",
                completedAt = TODAY_START,
                sortOrder = 1024,
            ),
            // 상한이 없어야 구독 중 자정을 넘겨 완료한 행이 그 자리에 남는다.
            task(
                id = "nextDay",
                plannedFor = null,
                status = "done",
                completedAt = "2026-06-11T00:30:00.000Z",
                sortOrder = 2048,
            ),
            task(
                id = "yesterday",
                plannedFor = null,
                status = "done",
                completedAt = "2026-06-09T23:59:59.999Z",
                sortOrder = 3072,
            ),
            task(id = "noStamp", plannedFor = null, status = "done", completedAt = null, sortOrder = 4096),
            // 서브쿼리의 부모 조건이 바깥과 같아야 경계 안쪽 부모의 자식만 따라온다.
            task(id = "c-atBound", parentId = "atBound", plannedFor = null, sortOrder = 1024),
            task(id = "c-nextDay", parentId = "nextDay", plannedFor = null, sortOrder = 2048),
            task(id = "c-yesterday", parentId = "yesterday", plannedFor = null, sortOrder = 3072),
            task(id = "c-noStamp", parentId = "noStamp", plannedFor = null, sortOrder = 4096),
        )

        assertThat(dao.observeInbox(TODAY_START).first().map { it.id })
            .containsExactly("atBound", "nextDay", "c-atBound", "c-nextDay")
            .inOrder()
    }

    @Test
    fun observeInbox_activeParentsSurviveTheNextDay_doneParentsDoNot() = runTest {
        seed(
            task(id = "active", plannedFor = null, sortOrder = 1024),
            task(
                id = "doneToday",
                plannedFor = null,
                status = "done",
                completedAt = TODAY_DONE_AT,
                sortOrder = 2048,
            ),
        )

        assertThat(dao.observeInbox(TODAY_START).first().map { it.id })
            .containsExactly("active", "doneToday")
            .inOrder()
        assertThat(dao.observeInbox(NEXT_DAY_START).first().map { it.id }).containsExactly("active")
    }

    @Test
    fun observeInbox_afterStatusFlip_stillYieldsTheRowExactlyOnce() = runTest {
        seed(
            task(id = "flipped", importance = 1, plannedFor = null, sortOrder = 1024),
            task(id = "stays", importance = 2, plannedFor = null, sortOrder = 2048),
        )
        assertThat(dao.observeInbox(TODAY_START).first().map { it.id })
            .containsExactly("flipped", "stays").inOrder()

        dao.setStatus("flipped", status = "done", completedAt = TODAY_DONE_AT, updatedAt = T1)

        val rows = dao.observeInbox(TODAY_START).first()
        assertThat(rows.filter { it.id == "flipped" }).hasSize(1)
        assertThat(rows.first { it.id == "flipped" }.status).isEqualTo("done")
        // 뒤집힌 행은 done 블록으로 옮겨간다 — importance 1 이어도 활성 뒤다.
        assertThat(rows.map { it.id }).containsExactly("stays", "flipped").inOrder()

        dao.setStatus("flipped", status = "active", completedAt = null, updatedAt = T1)

        val reverted = dao.observeInbox(TODAY_START).first()
        assertThat(reverted.filter { it.id == "flipped" }).hasSize(1)
        assertThat(reverted.map { it.id }).containsExactly("flipped", "stays").inOrder()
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
