package com.untangle.core.analytics.tti

import android.os.SystemClock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Abandoned traces are reclaimed by a **lazy sweep**: every entry point first closes open
 * traces older than the timeout as [TtiOutcome.TIMEOUT]. A timer would report a few seconds
 * sooner at the cost of a background scope this seam does not otherwise need — the next
 * interaction reclaims them just as well.
 */
@Singleton
class TtiTracker internal constructor(
    private val ttiReport: TtiReport,
    private val clock: () -> Long,
) {

    @Inject
    constructor(ttiReport: TtiReport) : this(ttiReport, { SystemClock.elapsedRealtime() })

    private val traces = LinkedHashMap<String, OpenTrace>()

    @Synchronized
    fun start(trace: String) {
        val now = sweep()
        traces.remove(trace)?.let { emit(trace, it, TtiOutcome.BOUNCE, now) }
        traces[trace] = OpenTrace(now)
        // Must follow the BOUNCE above: a sink keyed by trace name has to close the old
        // entry before this call opens a new one under the same key.
        ttiReport.onStart(trace)
    }

    @Synchronized
    fun stage(stage: TtiStage, metadata: Map<String, String> = emptyMap()) {
        val now = sweep()
        val trace = traces.keys.lastOrNull() ?: return
        traces.getValue(trace).mark(stage, metadata, now)
    }

    @Synchronized
    fun stage(trace: String, stage: TtiStage, metadata: Map<String, String> = emptyMap()) {
        val now = sweep()
        traces[trace]?.mark(stage, metadata, now)
    }

    @Synchronized
    fun end(trace: String, outcome: TtiOutcome = TtiOutcome.SUCCESS) {
        val now = sweep()
        val open = traces.remove(trace) ?: return
        emit(trace, open, outcome, now)
    }

    @Synchronized
    fun cancelAll() {
        val now = sweep()
        val pending = traces.toList()
        traces.clear()
        for ((trace, open) in pending) emit(trace, open, TtiOutcome.BOUNCE, now)
    }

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
        const val TIMEOUT_MS = 20_000L
    }
}
