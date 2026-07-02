package com.untangle.core.ui.jank

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Composition-side access to the app's singleton [JankReporter], so core:ui's Compose
 * jank extensions (`TrackScrollJank`, `TrackPageJank`) can notify segment boundaries
 * without core:ui knowing about the app. The app provides the Hilt singleton in
 * `MainActivity.setContent` (`CompositionLocalProvider(LocalJankReporter provides ...)`).
 *
 * The default is a self-contained reporter draining into the no-op [ReleaseJankReport],
 * so previews/tests that don't provide one still work (frames are aggregated and
 * dropped) — same philosophy as analytics' no-op defaults.
 */
val LocalJankReporter = staticCompositionLocalOf<JankReporter> {
    JankReporter(ReleaseJankReport())
}
