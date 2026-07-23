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
 * Compose helpers for attaching JankStats state to frames: screens/scroll surfaces tag
 * the frames they produce so jank can be attributed to a named UI state (e.g.
 * "Todo:Scrolling"). Tracking itself is enabled/disabled by the Activity; these
 * extensions only annotate the metrics state while a composable is on screen, and
 * notify the aggregating [com.untangle.core.ui.jank.JankReporter] (via
 * [LocalJankReporter]) at segment boundaries.
 */

/** Retrieves the [PerformanceMetricsState.Holder] for the current [LocalView] hierarchy. */
@Composable
fun rememberMetricsStateHolder(): Holder {
    val localView = LocalView.current

    return remember(localView) {
        PerformanceMetricsState.getHolderForHierarchy(localView)
    }
}

/**
 * While [scrollableState] is scrolling, attaches a `Scrolling=true` state under
 * [stateName] (removed when scrolling stops) and drives the reporter's scroll
 * segmentation (`onScrollStart` cuts the idle bucket, `onScrollEnd` flushes the scroll
 * segment). The initial (non-scrolling) emission never triggers a spurious flush.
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
 * ([pageName] — by convention the core:navigation NavKey simple name) and drives the
 * reporter's page segmentation, re-running when [pageName] changes.
 *
 * The Chat overlay sheet renders in its **own window**, so its `putState` lands on the
 * sheet hierarchy's metrics holder (not the Activity-window JankStats instance) —
 * attribution still works because the page stack, not the state tag, decides the
 * bucket's page.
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

/** Tracks jank for the duration of a suspending [reportMetric]; re-runs when [keys] change. */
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
 * Tracks jank via [DisposableEffect] — attach a state on enter, clean up on dispose;
 * re-runs when [keys] change.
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
