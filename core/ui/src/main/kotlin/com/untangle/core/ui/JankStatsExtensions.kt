package com.untangle.core.ui

import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.DisposableEffectResult
import androidx.compose.runtime.DisposableEffectScope
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalView
import androidx.metrics.performance.PerformanceMetricsState
import androidx.metrics.performance.PerformanceMetricsState.Holder
import com.untangle.core.ui.jank.LocalJankReporter
import kotlinx.coroutines.CoroutineScope

/**
 * Compose helpers for attaching JankStats state to frames (NIA `JankStatsExtensions`).
 *
 * These let any screen/scroll surface tag the frames it produces so that janky frames
 * reported by the app's `JankStats` instance can be attributed to a named UI state
 * (e.g. "Todo:Scrolling"). Tracking itself is enabled/disabled by the Activity; these
 * extensions only annotate the metrics state while a composable is on screen.
 *
 * Since TEA-251 they additionally notify the aggregating [com.untangle.core.ui.jank.JankReporter]
 * (via [LocalJankReporter]) at segment boundaries — page enter/exit and scroll
 * start/end — so buckets are flushed and attributed per page/scroll segment.
 */

/**
 * Retrieves the current [PerformanceMetricsState.Holder] from the current [LocalView].
 */
@Composable
fun rememberMetricsStateHolder(): Holder {
    val localView = LocalView.current

    return remember(localView) {
        PerformanceMetricsState.getHolderForHierarchy(localView)
    }
}

/**
 * Manages the JankStats state, given a [stateName] and a corresponding [scrollableState].
 * While [scrollableState] is scrolling, a `Scrolling=true` state is attached under
 * [stateName]; it is removed once scrolling stops, so jank during a scroll is attributed
 * to that surface.
 *
 * Also drives the aggregating reporter's scroll segmentation: `onScrollStart` cuts the
 * idle bucket when a gesture begins and `onScrollEnd` flushes the scroll segment when it
 * stops. The initial (non-scrolling) emission never triggers a spurious flush.
 */
@Composable
fun TrackScrollJank(scrollableState: ScrollableState, stateName: String) {
    val metricsStateHolder = rememberMetricsStateHolder()
    val jankReporter = LocalJankReporter.current
    LaunchedEffect(metricsStateHolder, scrollableState, jankReporter) {
        var wasScrolling = false
        snapshotFlow { scrollableState.isScrollInProgress }.collect { isScrollInProgress ->
            metricsStateHolder.state?.apply {
                if (isScrollInProgress) {
                    putState(stateName, "Scrolling=true")
                } else {
                    removeState(stateName)
                }
            }
            if (isScrollInProgress) {
                jankReporter.onScrollStart()
                wasScrolling = true
            } else if (wasScrolling) {
                jankReporter.onScrollEnd()
                wasScrolling = false
            }
        }
    }
}

/**
 * Tags every frame produced while this composable is on screen with a `page` state
 * ([pageName] — by convention the core:navigation NavKey simple name, e.g. `"TodoRoute"`),
 * and drives the aggregating reporter's page segmentation (`onPageEnter` on entering the
 * composition / `onPageExit` on dispose), re-running when [pageName] changes.
 *
 * Call sites (app-owned): the NavDisplay back-stack top and the Chat overlay's
 * ModalBottomSheet content. Note the sheet renders in its **own window**, so its
 * `putState` lands on the sheet hierarchy's metrics holder (not tracked by the
 * Activity-window JankStats instance) — reporter-side attribution still works because
 * the page stack, not the state tag, decides the bucket's page.
 */
@Composable
fun TrackPageJank(pageName: String) {
    val jankReporter = LocalJankReporter.current
    TrackDisposableJank(pageName, jankReporter) { metricsHolder ->
        metricsHolder.state?.putState("page", pageName)
        jankReporter.onPageEnter(pageName)
        onDispose {
            jankReporter.onPageExit(pageName)
            // NOTE: with enter-before-dispose transition ordering this could drop the
            // incoming page's tag; harmless in the current one-tab topology (single
            // back-stack destination + separate-window overlay).
            metricsHolder.state?.removeState("page")
        }
    }
}

/**
 * Tracks jank for the duration of a suspending [reportMetric], re-running whenever any
 * of [keys] changes. Use for state that maps cleanly to a coroutine/effect lifecycle.
 */
@Composable
fun TrackJank(
    vararg keys: Any?,
    reportMetric: suspend CoroutineScope.(state: Holder) -> Unit,
) {
    val metricsHolder = rememberMetricsStateHolder()
    LaunchedEffect(metricsHolder, *keys) {
        reportMetric(metricsHolder)
    }
}

/**
 * Tracks jank using a [DisposableEffect], so the caller can attach a state on enter and
 * clean it up on dispose. Re-runs whenever any of [keys] changes.
 */
@Composable
fun TrackDisposableJank(
    vararg keys: Any?,
    reportMetric: DisposableEffectScope.(state: Holder) -> DisposableEffectResult,
) {
    val metricsHolder = rememberMetricsStateHolder()
    DisposableEffect(metricsHolder, *keys) {
        reportMetric(metricsHolder)
    }
}
