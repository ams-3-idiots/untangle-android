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
import kotlinx.coroutines.CoroutineScope

/**
 * Compose helpers for attaching JankStats state to frames (NIA `JankStatsExtensions`).
 *
 * These let any screen/scroll surface tag the frames it produces so that janky frames
 * reported by the app's `JankStats` instance can be attributed to a named UI state
 * (e.g. "Inbox:Scrolling"). Tracking itself is enabled/disabled by the Activity; these
 * extensions only annotate the metrics state while a composable is on screen.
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
 */
@Composable
fun TrackScrollJank(scrollableState: ScrollableState, stateName: String) {
    val metricsStateHolder = rememberMetricsStateHolder()
    LaunchedEffect(metricsStateHolder, scrollableState) {
        snapshotFlow { scrollableState.isScrollInProgress }.collect { isScrollInProgress ->
            metricsStateHolder.state?.apply {
                if (isScrollInProgress) {
                    putState(stateName, "Scrolling=true")
                } else {
                    removeState(stateName)
                }
            }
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
