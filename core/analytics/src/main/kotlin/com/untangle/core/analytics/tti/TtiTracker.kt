package com.untangle.core.analytics.tti

import android.os.SystemClock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Collects multi-stage time-to-interactive traces: [start] opens one, [stage] marks a
 * milestone, [end] closes it into a [TtiSnapshot] for the [TtiReport] sink.
 *
 * Timing reads `SystemClock.elapsedRealtime()` — monotonic since boot, so a device clock
 * change mid-trace cannot produce a negative or inflated duration. The clock is a
 * constructor seam so tests can drive it without the Android framework.
 *
 * Abandoned traces are reclaimed by a **lazy sweep**: every entry point first closes open
 * traces older than the timeout as [TtiOutcome.TIMEOUT]. A timer would report a few
 * seconds sooner at the cost of a background scope this seam does not otherwise need —
 * the next interaction reclaims them just as well.
 *
 * Threading: callers are coroutines on arbitrary dispatchers, so every method is
 * `@Synchronized`.
 */
@Singleton
class TtiTracker internal constructor(
    private val ttiReport: TtiReport,
    private val clock: () -> Long,
) {

    @Inject
    constructor(ttiReport: TtiReport) : this(ttiReport, { SystemClock.elapsedRealtime() })

    /** Open traces in start order — the last entry is the most recently started one. */
    private val traces = LinkedHashMap<String, OpenTrace>()

    /** Opens [trace]. A trace of the same name still open is closed as [TtiOutcome.BOUNCE]. */
    @Synchronized
    fun start(trace: String) {
        val now = sweep()
        traces.remove(trace)?.let { emit(trace, it, TtiOutcome.BOUNCE, now) }
        traces[trace] = OpenTrace(now)
        // Must follow the BOUNCE above: a sink keyed by trace name has to close the old
        // entry before this call opens a new one under the same key.
        ttiReport.onStart(trace)
    }

    /** Marks [stage] on the most recently started open trace; no-op when none is open. */
    @Synchronized
    fun stage(stage: TtiStage, metadata: Map<String, String> = emptyMap()) {
        val now = sweep()
        val trace = traces.keys.lastOrNull() ?: return
        traces.getValue(trace).mark(stage, metadata, now)
    }

    /** Marks [stage] on [trace]; no-op when that trace is not open. */
    @Synchronized
    fun stage(trace: String, stage: TtiStage, metadata: Map<String, String> = emptyMap()) {
        val now = sweep()
        traces[trace]?.mark(stage, metadata, now)
    }

    /** Closes [trace] with [outcome]; no-op when that trace is not open. */
    @Synchronized
    fun end(trace: String, outcome: TtiOutcome = TtiOutcome.SUCCESS) {
        val now = sweep()
        val open = traces.remove(trace) ?: return
        emit(trace, open, outcome, now)
    }

    /** Closes every open trace as [TtiOutcome.BOUNCE] — the user left mid-flight. */
    @Synchronized
    fun cancelAll() {
        val now = sweep()
        val pending = traces.toList()
        traces.clear()
        for ((trace, open) in pending) emit(trace, open, TtiOutcome.BOUNCE, now)
    }

    /** Closes traces past [TIMEOUT_MS] and returns the timestamp the caller should use. */
    private fun sweep(): Long {
        val now = clock()
        if (traces.isEmpty()) return now
        val expired = traces.filterValues { now - it.startedAt >= TIMEOUT_MS }
        for (trace in expired.keys) traces.remove(trace)
        for ((trace, open) in expired) emit(trace, open, TtiOutcome.TIMEOUT, now)
        return now
    }

    private fun emit(trace: String, open: OpenTrace, outcome: TtiOutcome, now: Long) {
        ttiReport.report(
            TtiSnapshot(
                trace = trace,
                outcome = outcome,
                totalMs = now - open.startedAt,
                stages = open.stages.toList(),
            ),
        )
    }

    private class OpenTrace(val startedAt: Long) {

        val stages = mutableListOf<TtiSnapshot.Stage>()

        fun mark(stage: TtiStage, metadata: Map<String, String>, now: Long) {
            val atMs = now - startedAt
            stages += TtiSnapshot.Stage(
                stage = stage,
                atMs = atMs,
                deltaMs = atMs - (stages.lastOrNull()?.atMs ?: 0L),
                metadata = metadata.toMap(),
            )
        }
    }

    private companion object {
        /** An open trace at or past this age is reclaimed as [TtiOutcome.TIMEOUT]. */
        const val TIMEOUT_MS = 20_000L
    }
}
