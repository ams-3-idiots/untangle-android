package com.untangle.core.database

import com.google.common.truth.Truth.assertThat
import com.untangle.core.database.model.EngagementEventEntity
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
internal class TaskDaoCompletionEventTest : TaskDaoTestBase() {

    @Test
    fun updateStatusAndCompleteParent_recordsTheChosenRowDirect_andTheCascadedParentNot() = runTest {
        seed(
            task(id = "p", plannedFor = DAY),
            task(id = "s", parentId = "p", plannedFor = TODAY),
        )

        val cascaded = dao.updateStatusAndCompleteParent("s", "done", completedAt = T1, updatedAt = T1, ::newEventId)

        assertThat(cascaded).isTrue()
        assertThat(events()).containsExactly(
            event("event-1", 1, """{"taskId":"s","plannedFor":"$DAY","isSample":false,"checked":true,"direct":true}"""),
            event("event-2", 2, """{"taskId":"p","plannedFor":"$DAY","isSample":false,"checked":true,"direct":false}"""),
        ).inOrder()
    }

    @Test
    fun updateStatus_recordsNullPlannedForUnderAnUndatedParent_andTheSampleFlag() = runTest {
        seed(
            task(id = "p", plannedFor = null).copy(isSample = true),
            task(id = "s", parentId = "p", plannedFor = DAY).copy(isSample = true),
        )

        dao.updateStatus("s", "done", completedAt = T1, updatedAt = T1, ::newEventId)

        assertThat(events().single().properties)
            .isEqualTo("""{"taskId":"s","plannedFor":null,"isSample":true,"checked":true,"direct":true}""")
    }

    @Test
    fun updateStatus_recordsNothingWithoutADoneTransition() = runTest {
        seed(task(id = "a"), task(id = "d", status = "done", completedAt = T0))

        dao.updateStatus("a", "active", completedAt = null, updatedAt = T1, ::newEventId)
        dao.updateStatus("a", "archived", completedAt = null, updatedAt = T1, ::newEventId)
        dao.updateStatus("d", "done", completedAt = T1, updatedAt = T1, ::newEventId)
        dao.updateStatus("missing", "done", completedAt = T1, updatedAt = T1, ::newEventId)

        assertThat(events()).isEmpty()
    }

    @Test
    fun updateStatus_recordsAReopenAsUnchecked() = runTest {
        seed(task(id = "d", status = "done", completedAt = T0))

        dao.updateStatus("d", "active", completedAt = null, updatedAt = T1, ::newEventId)

        assertThat(events().single().properties)
            .isEqualTo("""{"taskId":"d","plannedFor":"$DAY","isSample":false,"checked":false,"direct":true}""")
    }

    @Test
    fun transitionWrappers_recordOnlyARealTransition() = runTest {
        seed(task(id = "planned", plannedFor = DAY), task(id = "undated", plannedFor = null))

        dao.transitionStatusOfPlannedParent("planned", DAY, "active", "done", T1, T1, ::newEventId)
        dao.transitionStatusOfPlannedParent("planned", DAY, "active", "done", T1, T1, ::newEventId)
        dao.completeUndatedParent("undated", T1, T1, ::newEventId)
        dao.completeUndatedParent("undated", T1, T1, ::newEventId)

        assertThat(events().map { it.eventId to it.sequence })
            .containsExactly("event-1" to 1L, "event-2" to 2L).inOrder()
    }

    private suspend fun events(): List<EngagementEventEntity> = db.engagementDao().getPending(-1)

    private fun event(id: String, sequence: Long, properties: String) = EngagementEventEntity(
        eventId = id,
        installationId = null,
        sequence = sequence,
        type = "task_completion_changed",
        occurredAt = T1,
        properties = properties,
        rejectedReason = null,
    )
}
