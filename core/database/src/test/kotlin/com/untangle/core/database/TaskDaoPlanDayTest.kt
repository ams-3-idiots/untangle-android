package com.untangle.core.database

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 계획 탭이 읽는 스트림 — [TaskDao.observePlanDay] 의 그날·전날 선택과 부모 경유 자식 선택,
 * 그리고 전날 행에도 걸리는 [TaskDao.transitionStatusOfPlannedParent].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
internal class TaskDaoPlanDayTest : TaskDaoTestBase() {

    // 베이스의 DAY_PREV 는 DAY 의 전날이 아니다 — 이 쿼리의 "전날"은 DAY 바로 하루 앞이다.
    private companion object {
        const val DAY_BEFORE = "2026-05-31"
        const val DAY_TWO_BEFORE = "2026-05-30"
        const val DAY_AFTER = "2026-06-02"
    }

    @Test
    fun observePlanDay_includesTheDayAndTheDayBeforeActiveAndDone_orderedByCreatedAtThenId() = runTest {
        seed(
            task(id = "tieB", createdAt = "2026-06-01T03:00:00.000Z"),
            task(id = "tieA", createdAt = "2026-06-01T03:00:00.000Z"),
            // id 순이면 "prev" 가 "doneToday" 뒤로 가므로 created_at 이 먼저임을 가른다.
            task(id = "prev", plannedFor = DAY_BEFORE, createdAt = "2026-05-31T22:00:00.000Z"),
            task(id = "doneToday", status = "done", createdAt = "2026-06-01T01:00:00.000Z"),
            task(id = "archived", status = "archived"),
            task(id = "twoBefore", plannedFor = DAY_TWO_BEFORE),
            task(id = "nextDay", plannedFor = DAY_AFTER),
            task(id = "unassigned", plannedFor = null),
            task(id = "deleted", deletedAt = T1),
            task(id = "prevArchived", plannedFor = DAY_BEFORE, status = "archived"),
            task(id = "prevDeleted", plannedFor = DAY_BEFORE, deletedAt = T1),
        )

        assertThat(dao.observePlanDay(DAY).first().map { it.id })
            .containsExactly("prev", "doneToday", "tieA", "tieB")
            .inOrder()
    }

    @Test
    fun observePlanDay_yieldsLiveChildrenOfIncludedParentsOnce_includingDoneChildren() = runTest {
        seed(
            task(id = "p"),
            task(id = "prevP", plannedFor = DAY_BEFORE),
            task(id = "archivedP", status = "archived"),
            task(id = "twoBeforeP", plannedFor = DAY_TWO_BEFORE),
            task(id = "deletedP", deletedAt = T1),
            task(id = "cActive", parentId = "p"),
            task(id = "cDone", parentId = "p", status = "done", completedAt = T1),
            task(id = "cDeleted", parentId = "p", deletedAt = T1),
            // 자식에는 날짜·상태 필터가 없다 — 날짜가 어긋난 자식도 부모를 따라온다.
            task(id = "cOtherDay", parentId = "p", plannedFor = DAY_OLD),
            task(id = "cPrev", parentId = "prevP", plannedFor = DAY_BEFORE),
            task(id = "cArchivedParent", parentId = "archivedP"),
            task(id = "cTwoBeforeParent", parentId = "twoBeforeP"),
            task(id = "cDeletedParent", parentId = "deletedP"),
        )

        val ids = dao.observePlanDay(DAY).first().map { it.id }

        assertThat(ids).hasSize(ids.toSet().size)
        assertThat(ids).containsExactly("p", "prevP", "cActive", "cDone", "cOtherDay", "cPrev")
    }

    @Test
    fun observePlanDay_computesThePreviousDayAcrossMonthYearAndLeapBoundaries() = runTest {
        seed(
            task(id = "feb28", plannedFor = "2026-02-28"),
            task(id = "feb27", plannedFor = "2026-02-27"),
            task(id = "dec31", plannedFor = "2025-12-31"),
            task(id = "dec30", plannedFor = "2025-12-30"),
            task(id = "leap", plannedFor = "2028-02-29"),
            task(id = "leapPrev", plannedFor = "2028-02-28"),
        )

        assertThat(dao.observePlanDay("2026-03-01").first().map { it.id }).containsExactly("feb28")
        assertThat(dao.observePlanDay("2026-01-01").first().map { it.id }).containsExactly("dec31")
        assertThat(dao.observePlanDay("2028-03-01").first().map { it.id }).containsExactly("leap")
    }

    @Test
    fun observePlanDay_afterParentCompletes_stillYieldsEachIdExactlyOnce() = runTest {
        seed(
            task(id = "p", createdAt = "2026-06-01T01:00:00.000Z"),
            task(id = "c", parentId = "p", createdAt = "2026-06-01T02:00:00.000Z"),
        )
        assertThat(dao.observePlanDay(DAY).first().map { it.id })
            .containsExactly("p", "c").inOrder()

        dao.setStatus("p", status = "done", completedAt = T1, updatedAt = T1)

        val rows = dao.observePlanDay(DAY).first()
        assertThat(rows.map { it.id }).containsExactly("p", "c").inOrder()
        assertThat(rows.first { it.id == "p" }.status).isEqualTo("done")
    }

    @Test
    fun transitionStatusOfPlannedParent_keepsEditedAt_andClearsCompletedAtWhenReopened() = runTest {
        seed(task(id = "edited", editedAt = E0))

        dao.transitionStatusOfPlannedParent(
            id = "edited",
            day = DAY,
            from = "active",
            to = "done",
            completedAt = T1,
            updatedAt = T1,
        )

        assertThat(rawColumn("edited", "status")).isEqualTo("done")
        assertThat(rawColumn("edited", "completed_at")).isEqualTo(T1)
        assertThat(rawColumn("edited", "edited_at")).isEqualTo(E0)

        dao.transitionStatusOfPlannedParent(
            id = "edited",
            day = DAY,
            from = "done",
            to = "active",
            completedAt = null,
            updatedAt = E1,
        )

        assertThat(rawColumn("edited", "status")).isEqualTo("active")
        assertThat(rawColumn("edited", "completed_at")).isNull()
        assertThat(rawColumn("edited", "edited_at")).isEqualTo(E0)
        assertThat(rawColumn("edited", "updated_at")).isEqualTo(E1)
    }

    @Test
    fun transitionStatusOfPlannedParent_changesAPreviousDayRowOnlyWithThatRowsPlannedFor() = runTest {
        seed(task(id = "carry", plannedFor = DAY_BEFORE))

        val wrongDay = dao.transitionStatusOfPlannedParent(
            id = "carry",
            day = DAY,
            from = "active",
            to = "done",
            completedAt = T1,
            updatedAt = T1,
        )

        assertThat(wrongDay).isNull()
        assertThat(rawColumn("carry", "status")).isEqualTo("active")
        assertThat(rawColumn("carry", "completed_at")).isNull()

        val rightDay = dao.transitionStatusOfPlannedParent(
            id = "carry",
            day = DAY_BEFORE,
            from = "active",
            to = "done",
            completedAt = T1,
            updatedAt = T1,
        )

        assertThat(rightDay?.plannedFor).isEqualTo(DAY_BEFORE)
        assertThat(rawColumn("carry", "status")).isEqualTo("done")
    }
}
