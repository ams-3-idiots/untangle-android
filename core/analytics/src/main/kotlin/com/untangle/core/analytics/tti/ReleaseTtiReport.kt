package com.untangle.core.analytics.tti

import com.google.firebase.perf.FirebasePerformance
import com.google.firebase.perf.metrics.Trace
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Release-build [TtiReport]: each trace becomes a Firebase Performance **custom trace**,
 * which is what puts the wait on a percentile dashboard. Bound in the `release` build type
 * (src/release TtiReportModule).
 *
 * A `Trace` records the wall clock between its own `start()` and `stop()`, so it is opened
 * in [onStart] rather than rebuilt in [report] — starting and stopping on the finished
 * snapshot would report a duration of zero. A [report] with no open counterpart is dropped
 * silently: instrumentation must not break the product path.
 *
 * Payload, within Firebase's per-trace limits (5 custom attributes, 32 custom metrics):
 * - **duration** = the trace itself. There is no `total_ms` metric — a second number for
 *   the same wait can drift from the duration the console builds its percentiles on.
 * - **`outcome`** = the one attribute. Every outcome is stopped, not just success; dropping
 *   the rest would hide exactly the waits that hurt (failed, abandoned, timed out).
 * - **stages** = metrics. [TtiStage.RETRY] repeats within a trace, so it increments a
 *   counter — `putMetric` would overwrite, making two retries look like one.
 * - [TtiSnapshot.Stage.metadata] is not lifted: its keys are consumer-owned and unbounded,
 *   and only five attributes exist per trace.
 *
 * Lives in src/main so it also compiles under debug — safe because `firebase-perf` is an
 * all-variant dependency and this class is only instantiated by the release binding.
 */
@Singleton
internal class ReleaseTtiReport @Inject constructor(
    private val performance: FirebasePerformance,
) : TtiReport {

    /** Traces running right now, keyed by the tracker's name (pre-normalisation). */
    private val running = mutableMapOf<String, Trace>()

    @Synchronized
    override fun onStart(trace: String) {
        running[trace] = performance.newTrace(trace.toTraceName()).apply { start() }
    }

    @Synchronized
    override fun report(snapshot: TtiSnapshot) {
        val trace = running.remove(snapshot.trace) ?: return
        trace.putAttribute(ATTRIBUTE_OUTCOME, snapshot.outcome.name.lowercase(Locale.US))
        for (stage in snapshot.stages) {
            when (stage.stage) {
                TtiStage.SESSION_READY -> trace.putMetric(METRIC_SESSION_READY_MS, stage.atMs)
                TtiStage.RESPONSE -> trace.putMetric(METRIC_RESPONSE_MS, stage.atMs)
                TtiStage.RETRY -> trace.incrementMetric(METRIC_RETRY_COUNT, 1L)
            }
        }
        trace.stop()
    }

    /**
     * The trace name **is** the metric key in the Firebase console, and a key cannot be
     * renamed later without splitting its history — so it is narrowed to alphanumerics and
     * underscore, the charset Firebase uses for its own identifiers, instead of relying on
     * undocumented backend tolerance for characters like `:`. `chat:brain_dump` therefore
     * arrives as `chat_brain_dump`.
     *
     * The SDK itself rejects only names over [MAX_NAME_LENGTH] characters or starting with
     * `_` (reserved for its internal traces); both are handled here, and the trim runs
     * **after** the mapping because a leading `:` would otherwise become that `_`. A name
     * that normalises away entirely falls back to a shared bucket, since an empty name is
     * dropped.
     */
    private fun String.toTraceName(): String = buildString(length) {
        for (char in this@toTraceName) {
            append(if (char in 'a'..'z' || char in 'A'..'Z' || char in '0'..'9') char else '_')
        }
    }.trimStart('_').take(MAX_NAME_LENGTH).ifEmpty { FALLBACK_NAME }

    private companion object {
        const val ATTRIBUTE_OUTCOME = "outcome"
        const val METRIC_SESSION_READY_MS = "session_ready_ms"
        const val METRIC_RESPONSE_MS = "response_ms"
        const val METRIC_RETRY_COUNT = "retry_count"
        const val MAX_NAME_LENGTH = 100
        const val FALLBACK_NAME = "tti_unnamed"
    }
}
