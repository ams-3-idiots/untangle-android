package com.untangle.core.ui.jank

/**
 * Sink for aggregated jank snapshots — the seam between the always-on [JankReporter]
 * aggregation and where the data actually goes.
 *
 * Bound per **build type** via `@Binds` source-set modules (same shape as
 * core:analytics' Stub/Firebase split):
 * - `src/debug`  → [DebugJankReport]: one-line logcat summary (`UntangleJank`).
 * - `src/release`→ [ReleaseJankReport]: no-op seam; remote batched upload is a later
 *   change coordinated with network-engineer.
 */
interface JankReport {

    /** Consumes one aggregated segment. Must be cheap — called from the JankStats frame thread. */
    fun report(snapshot: JankSnapshot)
}
