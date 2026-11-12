package com.untangle.sync

import com.google.common.truth.Truth.assertThat
import com.untangle.core.calendar.CalendarCommandQueue
import com.untangle.core.calendar.CalendarProviderObserver
import com.untangle.sync.data.CalendarEventReconciler
import com.untangle.sync.data.CalendarReconcileResult
import com.untangle.core.database.dao.EventDao
import com.untangle.core.database.model.CalendarLinkEntity
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

class CalendarEventSyncTest {

    private val reconciler = mockk<CalendarEventReconciler>()

    @Test
    fun requestsDuringRun_runOnceMoreAfterItAndShareThatRun() = runTest(StandardTestDispatcher()) {
        val sync = sync()
        val gate = CompletableDeferred<Unit>()
        var runs = 0
        coEvery { reconciler.reconcile(any(), any()) } coAnswers {
            runs++
            if (runs == 1) gate.await()
            CalendarReconcileResult.SYNCED
        }

        val first = async { sync.reconcile() }
        runCurrent()
        val second = async { sync.reconcile() }
        val third = async { sync.reconcile() }
        runCurrent()
        assertThat(runs).isEqualTo(1)

        gate.complete(Unit)
        runCurrent()

        assertThat(listOf(first.await(), second.await(), third.await())).containsExactly(
            CalendarReconcileResult.SYNCED,
            CalendarReconcileResult.SYNCED,
            CalendarReconcileResult.SYNCED,
        )
        assertThat(runs).isEqualTo(2)
    }

    @Test
    fun caller_waitsUntilRunFinishesAndGetsItsResult() = runTest(StandardTestDispatcher()) {
        val sync = sync()
        val gate = CompletableDeferred<Unit>()
        coEvery { reconciler.reconcile(any(), any()) } coAnswers {
            gate.await()
            CalendarReconcileResult.SKIPPED
        }

        val result = async { sync.reconcile() }
        runCurrent()
        assertThat(result.isCompleted).isFalse()

        gate.complete(Unit)

        assertThat(result.await()).isEqualTo(CalendarReconcileResult.SKIPPED)
    }

    @Test
    fun failedRun_returnsFailed() = runTest(StandardTestDispatcher()) {
        val sync = sync()
        coEvery { reconciler.reconcile(any(), any()) } throws IllegalStateException("provider")

        assertThat(sync.reconcile()).isEqualTo(CalendarReconcileResult.FAILED)
        coVerify(exactly = 1) { reconciler.reconcile(any(), any()) }
    }

    @Test
    fun calendarLinkChange_requestsReconcileButTheFirstValueAndSameValueDoNot() = runTest(StandardTestDispatcher()) {
        val link = MutableStateFlow<CalendarLinkEntity?>(CALENDAR_A)
        val eventDao = mockk<EventDao> { every { observeCalendarLink() } returns link }
        coEvery { reconciler.reconcile(any(), any()) } returns CalendarReconcileResult.SYNCED
        val sync = CalendarEventSync(reconciler, mockk(), mockk(relaxed = true), eventDao, backgroundScope)
        sync.observeCalendarLink()
        runCurrent()
        coVerify(exactly = 0) { reconciler.reconcile(any(), any()) }

        link.value = CALENDAR_A.copy()
        runCurrent()
        coVerify(exactly = 0) { reconciler.reconcile(any(), any()) }

        link.value = CALENDAR_B
        runCurrent()
        coVerify(exactly = 1) { reconciler.reconcile(any(), any()) }

        link.value = null
        runCurrent()
        coVerify(exactly = 2) { reconciler.reconcile(any(), any()) }
    }

    @Test
    fun linkChangeInForeground_resubscribesObservationEndedByMissingPermission() = runTest(StandardTestDispatcher()) {
        val link = MutableStateFlow<CalendarLinkEntity?>(null)
        val eventDao = mockk<EventDao> { every { observeCalendarLink() } returns link }
        val observer = mockk<CalendarProviderObserver> { every { observeChanges() } returns flow { throw SecurityException() } }
        coEvery { reconciler.reconcile(any(), any()) } returns CalendarReconcileResult.SYNCED
        val sync = CalendarEventSync(reconciler, observer, mockk(relaxed = true), eventDao, backgroundScope)
        sync.observeCalendarLink()
        sync.onForeground()
        runCurrent()

        link.value = CALENDAR_A
        runCurrent()
        verify(exactly = 2) { observer.observeChanges() }

        sync.onBackground()
        link.value = CALENDAR_B
        runCurrent()
        verify(exactly = 2) { observer.observeChanges() }
    }

    @Test
    fun background_commitsPendingCalendarCommandNow() = runTest(StandardTestDispatcher()) {
        val queue = mockk<CalendarCommandQueue>(relaxed = true)

        sync(queue).onBackground()
        runCurrent()

        coVerify(exactly = 1) { queue.commitAllNow() }
    }

    @Test
    fun calendarLinkReadFailure_resubscribesAndStillSeesLaterChanges() = runTest(StandardTestDispatcher()) {
        val link = MutableStateFlow<CalendarLinkEntity?>(CALENDAR_A)
        var subscriptions = 0
        val eventDao = mockk<EventDao> {
            every { observeCalendarLink() } returns flow {
                if (subscriptions++ == 0) throw IllegalStateException("sqlite")
                emitAll(link)
            }
        }
        coEvery { reconciler.reconcile(any(), any()) } returns CalendarReconcileResult.SYNCED
        val sync = CalendarEventSync(reconciler, mockk(), mockk(relaxed = true), eventDao, backgroundScope)
        sync.observeCalendarLink()
        advanceTimeBy(RETRY_DELAY_MS)
        runCurrent()

        link.value = CALENDAR_B
        runCurrent()

        coVerify(exactly = 1) { reconciler.reconcile(any(), any()) }
    }

    private fun TestScope.sync(queue: CalendarCommandQueue = mockk(relaxed = true)) =
        CalendarEventSync(reconciler, mockk(), queue, mockk(), backgroundScope)

    private companion object {
        // retryOnError의 첫 재시도 지연(500ms)을 넘긴다.
        const val RETRY_DELAY_MS = 1_000L

        val CALENDAR_A = CalendarLinkEntity(accountName = "me@example.com", accountType = "com.google", calendarId = 7, calendarSyncId = "a")
        val CALENDAR_B = CALENDAR_A.copy(calendarId = 8, calendarSyncId = "b")
    }
}
