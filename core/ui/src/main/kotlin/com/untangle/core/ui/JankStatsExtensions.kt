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

/**
 * 챗 오버레이 시트는 **자체 window**라 `putState`가 Activity window의 JankStats가 아니라 시트
 * 계층 holder에 꽂힌다 — 버킷의 페이지는 상태 태그가 아니라 페이지 스택이 정하므로 귀속은 성립.
 */
@Composable
fun TrackPageJank(pageName: String) {
    val jankReporter = LocalJankReporter.current
    TrackDisposableJank(pageName, jankReporter) { metricsHolder ->
        metricsHolder.state?.putState("page", pageName)
        jankReporter.onPageEnter(pageName)
        onDispose {
            jankReporter.onPageExit(pageName)
            // enter-before-dispose 순서에서는 들어오는 페이지의 태그를 지울 수 있다. 현재
            // one-tab 위상(단일 백스택 목적지 + 별도 window 오버레이)에서는 무해.
            metricsHolder.state?.removeState("page")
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
