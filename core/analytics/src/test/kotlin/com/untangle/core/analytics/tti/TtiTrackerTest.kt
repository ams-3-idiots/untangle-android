package com.untangle.core.analytics.tti

import android.os.SystemClock
import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import org.junit.After
import org.junit.Before
import org.junit.Test

class TtiTrackerTest {

    private val calls = mutableListOf<SinkCall>()

    private val reported: List<TtiSnapshot>
        get() = calls.filterIsInstance<SinkCall.Reported>().map { it.snapshot }

    private val report = object : TtiReport {
        override fun onStart(trace: String) {
            calls += SinkCall.Started(trace)
        }

        override fun report(snapshot: TtiSnapshot) {
            calls += SinkCall.Reported(snapshot)
        }
    }

    private var now = 0L

    private val tracker = TtiTracker(report)

    @Before
    fun setUp() {
        mockkStatic(SystemClock::class)
        every { SystemClock.elapsedRealtime() } answers { now }
    }

    @After
    fun tearDown() {
        unmockkStatic(SystemClock::class)
    }

    @Test
    fun stages_carryElapsedSinceStartAndSincePreviousStage() {
        tracker.start(TRACE)
        now = 812
        tracker.stage(TtiStage.SESSION_READY)
        now = 4180
        tracker.stage(TtiStage.RESPONSE)
        now = 4231
        tracker.end(TRACE)

        val snapshot = reported.single()
        assertThat(snapshot.trace).isEqualTo(TRACE)
        assertThat(snapshot.outcome).isEqualTo(TtiOutcome.SUCCESS)
        assertThat(snapshot.totalMs).isEqualTo(4231L)
        assertThat(snapshot.stages.map { it.stage })
            .containsExactly(TtiStage.SESSION_READY, TtiStage.RESPONSE)
            .inOrder()
        assertThat(snapshot.stages[0].atMs).isEqualTo(812L)
        assertThat(snapshot.stages[0].deltaMs).isEqualTo(812L)
        assertThat(snapshot.stages[1].atMs).isEqualTo(4180L)
        assertThat(snapshot.stages[1].deltaMs).isEqualTo(3368L)
    }

    @Test
    fun stageMetadata_ridesAlongOnTheSnapshot() {
        tracker.start(TRACE)
        now = 100
        tracker.stage(TtiStage.RESPONSE, mapOf("attempt" to "2"))
        tracker.end(TRACE, TtiOutcome.FAILURE)

        val snapshot = reported.single()
        assertThat(snapshot.outcome).isEqualTo(TtiOutcome.FAILURE)
        assertThat(snapshot.stages.single().metadata).containsExactly("attempt", "2")
    }

    @Test
    fun anonymousStage_attachesToTheMostRecentlyStartedTrace() {
        tracker.start("outer")
        now = 10
        tracker.start("inner")
        now = 30
        tracker.stage(TtiStage.RESPONSE)

        tracker.end("inner")
        tracker.end("outer")

        val inner = reported.first { it.trace == "inner" }
        val outer = reported.first { it.trace == "outer" }
        assertThat(inner.stages.map { it.stage }).containsExactly(TtiStage.RESPONSE)
        assertThat(inner.stages.single().atMs).isEqualTo(20L)
        assertThat(outer.stages).isEmpty()
    }

    @Test
    fun anonymousStage_withoutAnyOpenTrace_isNoOp() {
        tracker.stage(TtiStage.RESPONSE)

        assertThat(reported).isEmpty()
    }

    @Test
    fun namedStage_forUnknownTrace_isNoOp() {
        tracker.start(TRACE)
        tracker.stage("other", TtiStage.RESPONSE)
        tracker.end(TRACE)

        assertThat(reported.single().stages).isEmpty()
    }

    @Test
    fun end_forUnknownTrace_reportsNothing() {
        tracker.end("never-started")

        assertThat(reported).isEmpty()
    }

    @Test
    fun end_twice_reportsOnce() {
        tracker.start(TRACE)
        tracker.end(TRACE)
        tracker.end(TRACE)

        assertThat(reported).hasSize(1)
    }

    @Test
    fun staleTrace_isReclaimedAsTimeoutExactlyOnce() {
        tracker.start(TRACE)
        now = 20_000
        tracker.stage(TtiStage.RESPONSE)

        val snapshot = reported.single()
        assertThat(snapshot.trace).isEqualTo(TRACE)
        assertThat(snapshot.outcome).isEqualTo(TtiOutcome.TIMEOUT)
        assertThat(snapshot.totalMs).isEqualTo(20_000L)
        assertThat(snapshot.stages).isEmpty()

        now = 30_000
        tracker.end(TRACE)
        tracker.cancelAll()
        assertThat(reported).hasSize(1)
    }

    @Test
    fun traceJustUnderTheTimeout_staysOpen() {
        tracker.start(TRACE)
        now = 19_999
        tracker.stage(TtiStage.RESPONSE)

        assertThat(reported).isEmpty()

        tracker.end(TRACE)
        assertThat(reported.single().outcome).isEqualTo(TtiOutcome.SUCCESS)
    }

    @Test
    fun cancelAll_closesEveryOpenTraceAsBounce() {
        tracker.start("first")
        tracker.start("second")
        now = 500
        tracker.cancelAll()

        assertThat(reported.map { it.trace }).containsExactly("first", "second")
        assertThat(reported.map { it.outcome })
            .containsExactly(TtiOutcome.BOUNCE, TtiOutcome.BOUNCE)
        assertThat(reported.map { it.totalMs }).containsExactly(500L, 500L)

        tracker.cancelAll()
        assertThat(reported).hasSize(2)
    }

    @Test
    fun restartingSameTrace_bouncesThePreviousOne() {
        tracker.start(TRACE)
        now = 300
        tracker.start(TRACE)

        assertThat(reported.single().outcome).isEqualTo(TtiOutcome.BOUNCE)
        assertThat(reported.single().totalMs).isEqualTo(300L)

        now = 900
        tracker.end(TRACE)

        val second = reported.last()
        assertThat(second.outcome).isEqualTo(TtiOutcome.SUCCESS)
        assertThat(second.totalMs).isEqualTo(600L)
    }

    @Test
    fun start_opensTheSinkExactlyOnce() {
        tracker.start(TRACE)
        now = 40
        tracker.stage(TtiStage.RESPONSE)
        tracker.end(TRACE)

        assertThat(calls.filterIsInstance<SinkCall.Started>().map { it.trace })
            .containsExactly(TRACE)
    }

    @Test
    fun sinkIsOpened_beforeTheTraceIsReported() {
        tracker.start(TRACE)
        now = 40
        tracker.stage(TtiStage.RESPONSE)
        tracker.end(TRACE)

        assertThat(calls).hasSize(2)
        assertThat(calls.first()).isEqualTo(SinkCall.Started(TRACE))
        val reportedCall = calls.last() as SinkCall.Reported
        assertThat(reportedCall.snapshot.stages.map { it.stage })
            .containsExactly(TtiStage.RESPONSE)
    }

    @Test
    fun restartingSameTrace_reportsTheBounceBeforeOpeningTheNewSink() {
        tracker.start(TRACE)
        now = 300
        tracker.start(TRACE)

        assertThat(calls).hasSize(3)
        assertThat(calls[0]).isEqualTo(SinkCall.Started(TRACE))
        assertThat((calls[1] as SinkCall.Reported).snapshot.outcome)
            .isEqualTo(TtiOutcome.BOUNCE)
        assertThat(calls[2]).isEqualTo(SinkCall.Started(TRACE))
    }

    private sealed interface SinkCall {
        data class Started(val trace: String) : SinkCall
        data class Reported(val snapshot: TtiSnapshot) : SinkCall
    }

    private companion object {
        const val TRACE = "chat:brain_dump"
    }
}
