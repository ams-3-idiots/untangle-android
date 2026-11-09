package com.untangle.sync

import com.google.common.truth.Truth.assertThat
import com.untangle.sync.data.CalendarEventReconciler
import com.untangle.sync.data.CalendarReconcileResult
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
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

    private fun TestScope.sync() = CalendarEventSync(reconciler, mockk(), mockk(), backgroundScope)
}
