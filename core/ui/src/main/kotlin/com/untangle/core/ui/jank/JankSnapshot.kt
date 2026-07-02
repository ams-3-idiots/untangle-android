package com.untangle.core.ui.jank

/**
 * An aggregated, page-attributed summary of one *segment* of frames, produced by
 * [JankReporter] when a bucket is flushed (page/scroll boundary, app background,
 * jank threshold) or when a single frozen frame is reported immediately.
 *
 * This is the payload handed to the [JankReport] sink — one snapshot per segment
 * instead of one log line per janky frame (TEA-251 aggregation upgrade).
 *
 * @property page the page the frames are attributed to — a `core:navigation` NavKey
 *   simple name (`"TodoRoute"` / `"ChatRoute"`), maintained by [JankReporter]'s page
 *   stack via `onPageEnter`/`onPageExit`.
 * @property reason what closed this segment; see [Reason].
 * @property totalFrames number of frames accumulated in the segment
 *   (`1` for [Reason.FROZEN_FRAME] snapshots, which describe a single frame).
 * @property jankFrames frames JankStats flagged as janky (`isJank`).
 * @property frozenFrames frames ≥ 700ms (Android Vitals frozen-frame threshold).
 * @property maxFrameDurationMs worst frame duration in the segment, in milliseconds.
 * @property sumFrameDurationMs sum of all frame durations, in milliseconds.
 * @property states JankStats [androidx.metrics.performance.StateInfo] tags observed on
 *   *janky* frames, aggregated as `"key=value"` → count of janky frames carrying that
 *   tag (e.g. `"todo:list=Scrolling=true" → 12`). Lets a sink attribute jank to a named
 *   UI state such as a scrolling list.
 */
data class JankSnapshot(
    val page: String,
    val reason: Reason,
    val totalFrames: Int,
    val jankFrames: Int,
    val frozenFrames: Int,
    val maxFrameDurationMs: Double,
    val sumFrameDurationMs: Double,
    val states: Map<String, Int>,
) {

    /** Fraction of frames in the segment that were janky, in `0.0..1.0`. */
    val jankRatio: Double
        get() = if (totalFrames == 0) 0.0 else jankFrames.toDouble() / totalFrames

    /** Mean frame duration of the segment, in milliseconds. */
    val avgFrameDurationMs: Double
        get() = if (totalFrames == 0) 0.0 else sumFrameDurationMs / totalFrames

    /**
     * Why the segment was closed and reported.
     *
     * - [PAGE_EXIT] — an **idle (non-scroll) segment** of a page was closed: the page
     *   was exited, a new page entered (safety-net flush of the previous page's
     *   residue), or a scroll *started* (the idle residue is cut so the scroll segment
     *   is measured in isolation). It does not always mean the user left the page —
     *   disambiguate with [states] (idle segments carry no `Scrolling=true` tag).
     * - [BACKGROUND] — the app went to the background (Activity `onStop`); residual
     *   bucket force-flushed so no frames are lost.
     * - [SCROLL_END] — a scroll segment ended; the snapshot covers the scroll.
     * - [THRESHOLD_EXCEEDED] — the running bucket hit the reporting threshold
     *   (sample ≥ 120 frames **and** jank ratio ≥ 5%) and was reported + reset
     *   mid-segment to avoid unbounded buckets while still preventing report spam.
     * - [FROZEN_FRAME] — a single frame ≥ 700ms, reported immediately and *separately*
     *   from the running bucket (which keeps accumulating).
     */
    enum class Reason {
        PAGE_EXIT,
        BACKGROUND,
        SCROLL_END,
        THRESHOLD_EXCEEDED,
        FROZEN_FRAME,
    }
}
