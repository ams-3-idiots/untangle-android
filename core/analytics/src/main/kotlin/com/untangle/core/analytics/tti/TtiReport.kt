package com.untangle.core.analytics.tti

interface TtiReport {

    /**
     * A trace opened. Sinks that must measure in real time start their own timer here — a
     * Firebase `Trace` records the wall clock between its own start and stop, so it cannot be
     * rebuilt from a finished [TtiSnapshot]. Default no-op.
     *
     * When a trace restarts under the same name, the [report] closing the old one arrives
     * **before** this call, so a sink keyed by trace name never overwrites a live entry.
     */
    fun onStart(trace: String) {}

    /** Must be cheap — called under [TtiTracker]'s lock. */
    fun report(snapshot: TtiSnapshot)
}
