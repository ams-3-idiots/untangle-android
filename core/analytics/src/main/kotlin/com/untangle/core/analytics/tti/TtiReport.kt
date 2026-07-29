package com.untangle.core.analytics.tti

/**
 * Sink for TTI traces — the seam between [TtiTracker] and where the timings go.
 *
 * Bound per **build type** via `@Binds` source-set modules:
 * - `src/debug`   → [DebugTtiReport]: one-line logcat summary (`UntangleTTI`).
 * - `src/release` → [ReleaseTtiReport]: Firebase Performance custom trace.
 */
interface TtiReport {

    /**
     * A trace opened. Sinks that must measure in real time start their own timer here — a
     * Firebase `Trace` records the wall clock between its own start and stop, so it cannot
     * be rebuilt from a finished [TtiSnapshot]. Default no-op: sinks that only consume
     * finished traces ignore it.
     *
     * When a trace restarts under the same name, the [report] closing the old one arrives
     * **before** this call, so a sink keyed by trace name never overwrites a live entry.
     */
    fun onStart(trace: String) {}

    /** Consumes one finished trace. Must be cheap — called under [TtiTracker]'s lock. */
    fun report(snapshot: TtiSnapshot)
}
