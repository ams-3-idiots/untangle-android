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

@Composable
fun rememberMetricsStateHolder(): Holder {
    val localView = LocalView.current

    return remember(localView) {
        PerformanceMetricsState.getHolderForHierarchy(localView)
    }
}

/** `wasScrolling` 가드가 없으면 최초(비스크롤) 방출이 스크롤 세그먼트를 헛되이 flush 한다. */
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

@Composable
fun TrackPageJank(pageName: String) {
    val jankReporter = LocalJankReporter.current
    TrackDisposableJank(pageName, jankReporter) { metricsHolder ->
        metricsHolder.state?.putState("page", pageName)
        jankReporter.onPageEnter(pageName)
        onDispose {
            val currentPage = jankReporter.onPageExit(pageName)
            metricsHolder.state?.apply {
                if (currentPage == null) {
                    removeState("page")
                } else {
                    putState("page", currentPage)
                }
            }
        }
    }
}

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
