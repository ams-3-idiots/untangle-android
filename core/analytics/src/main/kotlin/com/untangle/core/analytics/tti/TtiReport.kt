package com.untangle.core.analytics.tti

/**
 * Sink for finished TTI traces — the seam between [TtiTracker] and where the timings go.
 *
 * Bound per **build type** via `@Binds` source-set modules:
 * - `src/debug`   → [DebugTtiReport]: one-line logcat summary (`UntangleTTI`).
 * - `src/release` → [ReleaseTtiReport]: no-op seam — 원격 sink는 미배선
 *   (ReleaseTtiReport의 TODO가 추적).
 */
interface TtiReport {

    /** Consumes one finished trace. */
    fun report(snapshot: TtiSnapshot)
}
