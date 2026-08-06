package com.untangle.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.staticCompositionLocalOf
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.analytics.replay.api.SessionRecorder

/**
 * Compose-side instrumentation. The seams themselves ([AnalyticsHelper], [SessionRecorder]) stay
 * compose-free in core:analytics; everything that needs a composition — the ambient helpers and
 * screen-entry tracking — lives here.
 *
 * ViewModels do not use this path: they inject [AnalyticsHelper] directly.
 */

/**
 * Ambient [AnalyticsHelper], provided by the app in `MainActivity.setContent`.
 *
 * There is deliberately no fallback: instrumentation is only worth having if it is complete, and
 * a discarding default turns a missing provider into permanently absent data with no signal. A
 * composition root that forgets to provide should fail on first frame instead.
 *
 * The cost this would otherwise buy — previews of screens that track — is avoided by convention:
 * screen tracking belongs to Route/host composables, which are stateful and never previewed.
 */
val LocalAnalyticsHelper = staticCompositionLocalOf<AnalyticsHelper> {
    error("LocalAnalyticsHelper not provided")
}

/** Ambient [SessionRecorder], provided alongside [LocalAnalyticsHelper]; same no-fallback rule. */
val LocalSessionRecorder = staticCompositionLocalOf<SessionRecorder> {
    error("LocalSessionRecorder not provided")
}

/**
 * Logs GA4's `screen_view` once per screen entry, and again whenever [screenName] changes; the
 * same entry marks the screen on the session replay.
 *
 * The keyed [DisposableEffect] is the whole point: a screen recomposes constantly, and an
 * un-keyed log call would inflate views by an unbounded factor.
 *
 * Both backends are driven from this one place so a screen can never carry two different names —
 * that identity is what later joins a replay session to its events. The replay side additionally
 * needs the exit half: its screen name is state, not an event, so a screen left behind (the chat
 * overlay closing) has to hand the name back to the one underneath.
 *
 * [screenClass] disambiguates screens that share a name and defaults to [screenName]. The SDK's
 * automatic fill is never one of our screen names — it reports the Activity, and this app has one —
 * while GA4's Pages-and-screens report keys on screen class by default, so leaving it unsupplied
 * collapses every screen into a single row.
 *
 * The [DisposableEffect] keys on both, and [screenClass] derives purely from [screenName], so
 * neither key moves without the other and no extra `screen_view` fires; an explicit [screenClass]
 * that varies while the name does not would break that.
 */
@Composable
fun TrackScreenViewEvent(
    screenName: String,
    screenClass: String = screenName,
    analyticsHelper: AnalyticsHelper = LocalAnalyticsHelper.current,
    sessionRecorder: SessionRecorder = LocalSessionRecorder.current,
) = DisposableEffect(screenName, screenClass, analyticsHelper, sessionRecorder) {
    analyticsHelper.logScreenView(screenName, screenClass)
    sessionRecorder.enterScreen(screenName)
    onDispose { sessionRecorder.exitScreen(screenName) }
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
fun AnalyticsHelper.logScreenView(screenName: String, screenClass: String = screenName) {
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
