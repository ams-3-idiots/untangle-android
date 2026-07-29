package com.untangle.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.staticCompositionLocalOf
import com.untangle.core.analytics.AnalyticsHelper
import com.untangle.core.analytics.NoOpAnalyticsHelper

/**
 * Compose-side instrumentation. The seam itself ([AnalyticsHelper]) stays compose-free in
 * core:analytics; everything that needs a composition — the ambient helper and screen-entry
 * tracking — lives here.
 *
 * ViewModels do not use this path: they inject [AnalyticsHelper] directly.
 */

/**
 * Ambient [AnalyticsHelper], provided by the app in `MainActivity.setContent`.
 *
 * The default discards events, so previews and tests compose without a backend instead of
 * failing on a missing provider.
 */
val LocalAnalyticsHelper = staticCompositionLocalOf<AnalyticsHelper> { NoOpAnalyticsHelper() }

/**
 * Logs GA4's `screen_view` once per screen entry, and again whenever [screenName] changes.
 *
 * The keyed [DisposableEffect] is the whole point: a screen recomposes constantly, and an
 * un-keyed log call would inflate views by an unbounded factor.
 *
 * [screenClass] disambiguates screens that share a name. Omitted by default — this app is a
 * single Activity, so Firebase's automatic fill (`MainActivity`) carries no less information
 * than we could supply.
 */
@Composable
fun TrackScreenViewEvent(
    screenName: String,
    screenClass: String? = null,
    analyticsHelper: AnalyticsHelper = LocalAnalyticsHelper.current,
) = DisposableEffect(screenName, screenClass, analyticsHelper) {
    analyticsHelper.logScreenView(screenName, screenClass)
    onDispose { }
}

/**
 * GA4's standard screen event. Name and parameters are Google's, not ours: using them puts the
 * data in the built-in screen reports with no custom-dimension registration, and iOS emits the
 * identical names, so BigQuery joins the two platforms on one column.
 *
 * The wire names are `screen_name`/`screen_class` — **not** the `firebase_screen`/
 * `firebase_screen_class` columns they land in. Those columns are produced by the SDK; passing
 * them from the client is rejected ("Name starts with reserved prefix", verified on device).
 */
fun AnalyticsHelper.logScreenView(screenName: String, screenClass: String? = null) {
    logEvent(
        type = EVENT_SCREEN_VIEW,
        params = mapOf(
            PARAM_SCREEN_NAME to screenName,
            PARAM_SCREEN_CLASS to screenClass,
        ),
    )
}

private const val EVENT_SCREEN_VIEW = "screen_view"
private const val PARAM_SCREEN_NAME = "screen_name"
private const val PARAM_SCREEN_CLASS = "screen_class"
