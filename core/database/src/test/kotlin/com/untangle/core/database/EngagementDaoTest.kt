package com.untangle.core.database

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.untangle.core.database.dao.EngagementDao
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
internal class EngagementDaoTest {

    private lateinit var db: UntangleDatabase
    private lateinit var dao: EngagementDao

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            UntangleDatabase::class.java,
        ).allowMainThreadQueries().build()
        dao = db.engagementDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun sessionEvents_takeIncreasingSequencesFromOne_andShareTheSessionId() = runTest {
        dao.startSession("session-1", eventId = "e1", occurredAt = T0)
        dao.recordTodayTasksViewed("2026-06-01", eventId = "e2", occurredAt = T1)
        dao.endSession(eventId = "e3", occurredAt = T2)

        val events = dao.getPending(10)
        assertThat(events.map { it.sequence }).containsExactly(1L, 2L, 3L).inOrder()
        assertThat(events.map { it.type })
            .containsExactly("app_foregrounded", "today_tasks_viewed", "app_backgrounded").inOrder()
        assertThat(events[1].properties).isEqualTo("""{"sessionId":"session-1","targetDay":"2026-06-01"}""")
        assertThat(events[2].properties).isEqualTo("""{"sessionId":"session-1"}""")
        assertThat(dao.getCursor()?.sessionId).isNull()
        assertThat(dao.getCursor()?.nextSequence).isEqualTo(4L)
    }

    @Test
    fun todayTasksViewed_andEndSession_recordNothingWithoutAnOpenSession() = runTest {
        dao.recordTodayTasksViewed("2026-06-01", eventId = "e1", occurredAt = T0)
        dao.endSession(eventId = "e2", occurredAt = T0)
        dao.startSession("session-1", eventId = "e3", occurredAt = T0)
        dao.resetForProcessStart()
        dao.recordTodayTasksViewed("2026-06-01", eventId = "e4", occurredAt = T1)

        assertThat(dao.getPending(10).map { it.eventId }).containsExactly("e3")
    }

    @Test
    fun adoptInstallation_stampsUnownedRowsAndKeepsCounting() = runTest {
        dao.startSession("s", eventId = "e1", occurredAt = T0)
        dao.adoptInstallation("install-a")
        dao.endSession(eventId = "e2", occurredAt = T1)

        val events = dao.getPending(10)
        assertThat(events.map { it.installationId to it.sequence })
            .containsExactly("install-a" to 1L, "install-a" to 2L).inOrder()
    }

    @Test
    fun adoptInstallation_withAnotherIdDropsTheQueueAndRestartsAtOne() = runTest {
        dao.adoptInstallation("install-a")
        dao.startSession("s", eventId = "e1", occurredAt = T0)
        dao.adoptInstallation("install-a")
        assertThat(dao.getPending(10)).hasSize(1)

        dao.adoptInstallation("install-b")
        dao.endSession(eventId = "e2", occurredAt = T1)

        val events = dao.getPending(10)
        assertThat(events.map { Triple(it.eventId, it.installationId, it.sequence) })
            .containsExactly(Triple("e2", "install-b", 1L))
    }

    @Test
    fun resetQueue_dropsEventsAndLetsTheNextInstallationAdoptNewOnes() = runTest {
        dao.adoptInstallation("install-a")
        dao.startSession("s", eventId = "e1", occurredAt = T0)

        dao.resetQueue()
        dao.endSession(eventId = "e2", occurredAt = T1)
        dao.startSession("s2", eventId = "e3", occurredAt = T1)
        dao.adoptInstallation("install-b")

        val events = dao.getPending(10)
        assertThat(events.map { Triple(it.eventId, it.installationId, it.sequence) })
            .containsExactly(Triple("e3", "install-b", 1L))
    }

    @Test
    fun taskDataCleaner_dropsUnownedEventsSoTheNextAccountDoesNotAdoptThem() = runTest {
        dao.startSession("s", eventId = "e1", occurredAt = T0)

        TaskDataCleaner(db).clear()
        dao.adoptInstallation("install-b")

        assertThat(dao.getPending(10)).isEmpty()
    }

    @Test
    fun pending_skipsRejectedRows_andDeleteRemovesAccepted() = runTest {
        dao.startSession("s", eventId = "e1", occurredAt = T0)
        dao.endSession(eventId = "e2", occurredAt = T1)
        dao.startSession("s2", eventId = "e3", occurredAt = T2)

        dao.markRejected("e2", "sequence_conflict")
        dao.delete(listOf("e1"))

        assertThat(dao.getPending(10).map { it.eventId }).containsExactly("e3")
    }

    @Test
    fun trimTo_keepsTheNewestSequences_includingRejectedOnes() = runTest {
        dao.startSession("s", eventId = "e1", occurredAt = T0)
        dao.endSession(eventId = "e2", occurredAt = T1)
        dao.startSession("s2", eventId = "e3", occurredAt = T2)
        dao.markRejected("e1", "invalid")
        dao.markRejected("e3", "invalid")

        dao.trimTo(2)

        assertThat(dao.getPending(10).map { it.eventId }).containsExactly("e2")
        dao.delete(listOf("e2"))
        dao.trimTo(2)
        dao.endSession(eventId = "e4", occurredAt = T2)
        assertThat(dao.getPending(10).map { it.eventId to it.sequence }).containsExactly("e4" to 4L)
    }

    @Test
    fun activity_isObservedByKind_andClearedOnProcessStart() = runTest {
        dao.setActivity("todo_edit", "editing")
        dao.setActivity("timer", "focusing")
        dao.clearActivity("timer")

        assertThat(dao.observeActivity("editing").first()).isTrue()
        assertThat(dao.observeActivity("focusing").first()).isFalse()

        dao.resetForProcessStart()

        assertThat(dao.observeActivity("editing").first()).isFalse()
    }

    private companion object {
        const val T0 = "2026-06-01T00:00:00.000Z"
        const val T1 = "2026-06-01T01:00:00.000Z"
        const val T2 = "2026-06-01T02:00:00.000Z"
    }
}
