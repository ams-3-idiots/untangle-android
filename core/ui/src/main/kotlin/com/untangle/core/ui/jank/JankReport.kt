package com.untangle.core.ui.jank

/**
 * Sink for aggregated jank snapshots — the seam between the always-on [JankReporter]
 * aggregation and where the data actually goes.
 *
 * Bound per **build type** via `@Binds` source-set modules:
 * - `src/debug`  → [DebugJankReport]: one-line logcat summary (`UntangleJank`).
 * - `src/release`→ [ReleaseJankReport]: no-op seam — 원격 sink는 미배선
 *   (ReleaseJankReport의 TODO가 추적).
 */
interface JankReport {

    /** Consumes one aggregated segment. Must be cheap — called from the JankStats frame thread. */
    fun report(snapshot: JankSnapshot)
}
