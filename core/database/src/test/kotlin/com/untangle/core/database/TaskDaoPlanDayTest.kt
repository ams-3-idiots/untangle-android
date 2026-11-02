package com.untangle.core.database

import androidx.room.withTransaction
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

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

        assertThat(dao.observePlanDay(DAY).first().map { it.task.id })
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
            task(id = "cOtherDay", parentId = "p", plannedFor = DAY_OLD),
            task(id = "cPrev", parentId = "prevP", plannedFor = DAY_BEFORE),
            task(id = "cArchivedParent", parentId = "archivedP"),
            task(id = "cTwoBeforeParent", parentId = "twoBeforeP"),
            task(id = "cDeletedParent", parentId = "deletedP"),
        )

        val ids = dao.observePlanDay(DAY).first().map { it.task.id }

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

        assertThat(dao.observePlanDay("2026-03-01").first().map { it.task.id }).containsExactly("feb28")
        assertThat(dao.observePlanDay("2026-01-01").first().map { it.task.id }).containsExactly("dec31")
        assertThat(dao.observePlanDay("2028-03-01").first().map { it.task.id }).containsExactly("leap")
    }

    @Test
    fun observePlanDay_afterParentCompletes_stillYieldsEachIdExactlyOnce() = runTest {
        seed(
            task(id = "p", createdAt = "2026-06-01T01:00:00.000Z"),
            task(id = "c", parentId = "p", createdAt = "2026-06-01T02:00:00.000Z"),
        )
        assertThat(dao.observePlanDay(DAY).first().map { it.task.id })
            .containsExactly("p", "c").inOrder()

        dao.setStatus("p", status = "done", completedAt = T1, updatedAt = T1)

        val rows = dao.observePlanDay(DAY).first()
        assertThat(rows.map { it.task.id }).containsExactly("p", "c").inOrder()
        assertThat(rows.first { it.task.id == "p" }.task.status).isEqualTo("done")
    }

    @Test
    fun observePlanDay_carriesTheDropStampOnlyOnRowsThatHaveOne() = runTest {
        seed(task(id = "dropped"), task(id = "never"))
        dao.setDroppedAt("dropped", T1)

        val stamps = dao.observePlanDay(DAY).first().associate { it.task.id to it.droppedAt }

        assertThat(stamps).containsExactly("dropped", T1, "never", null)
    }

    @Test
    fun observePlanDay_carriesEachParentAndChildItsOwnDropStamp() = runTest {
        seed(
            task(id = "p"),
            task(id = "c", parentId = "p"),
            task(id = "c2", parentId = "p"),
        )
        dao.setDroppedAt("p", T1)
        dao.setDroppedAt("c", E1)

        val stamps = dao.observePlanDay(DAY).first().associate { it.task.id to it.droppedAt }

        assertThat(stamps).containsExactly("p", T1, "c", E1, "c2", null)
    }

    @Test
    fun setDroppedAt_overwritesThePreviousStampAndClearDroppedAtRemovesIt() = runTest {
        seed(task(id = "t"))

        dao.setDroppedAt("t", T1)
        dao.setDroppedAt("t", E1)
        assertThat(dao.observePlanDay(DAY).first().single().droppedAt).isEqualTo(E1)

        dao.clearDroppedAt("t")
        assertThat(dao.observePlanDay(DAY).first().single().droppedAt).isNull()
    }

    @Test
    fun getDroppedAt_readsTheStampAndIsNullWithoutOne() = runTest {
        seed(task(id = "t"))
        assertThat(dao.getDroppedAt("t")).isNull()

        dao.setDroppedAt("t", T1)
        assertThat(dao.getDroppedAt("t")).isEqualTo(T1)

        dao.setDroppedAt("t", E1)
        assertThat(dao.getDroppedAt("t")).isEqualTo(E1)

        dao.clearDroppedAt("t")
        assertThat(dao.getDroppedAt("t")).isNull()
    }

    @Test
    fun observePlanDay_keepsTheDropStampWhenSyncUpsertsTheTaskRow() = runTest {
        seed(task(id = "t"))
        dao.setDroppedAt("t", T1)

        // 동기화가 쓰는 upsert가 REPLACE(삭제 후 삽입)였다면 CASCADE로 값이 사라진다.
        dao.upsert(task(id = "t", title = "from server", updatedAt = E1))

        val row = dao.observePlanDay(DAY).first().single()
        assertThat(row.task.title).isEqualTo("from server")
        assertThat(row.droppedAt).isEqualTo(T1)
    }

    @Test
    fun observePlanDay_emitsOnceMoreWhenAMoveAndItsDropStampAreWrittenInOneTransaction() = runTest {
        seed(task(id = "t", plannedFor = DAY_BEFORE))

        dao.observePlanDay(DAY).test {
            val initial = awaitItem().single()
            assertThat(initial.task.plannedTime).isNull()
            assertThat(initial.droppedAt).isNull()

            db.withTransaction {
                dao.setPlannedDateTime("t", DAY, "09:00", T1)
                dao.setDroppedAt("t", T1)
            }

            val moved = awaitItem().single()
            assertThat(moved.task.plannedTime).isEqualTo("09:00")
            assertThat(moved.droppedAt).isEqualTo(T1)
            expectNoEvents()
        }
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
            newEventId = ::newEventId,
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
            newEventId = ::newEventId,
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
            newEventId = ::newEventId,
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
            newEventId = ::newEventId,
        )

        assertThat(rightDay?.plannedFor).isEqualTo(DAY_BEFORE)
        assertThat(rawColumn("carry", "status")).isEqualTo("done")
    }
}
