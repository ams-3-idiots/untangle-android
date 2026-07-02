package com.untangle.app.di

import android.app.Activity
import android.view.Window
import androidx.metrics.performance.JankStats
import com.untangle.core.ui.jank.JankReporter
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.components.ActivityComponent

/**
 * Activity-scoped wiring for JankStats (frame/jank performance monitoring), following
 * the NIA pattern. Installed in [ActivityComponent] because [JankStats] tracks a single
 * [Window], which is owned by the host Activity.
 *
 * The [JankStats] instance is injected as `dagger.Lazy<JankStats>` into the Activity and
 * its `isTrackingEnabled` flag is toggled with the Activity lifecycle (see MainActivity).
 */
@Module
@InstallIn(ActivityComponent::class)
object JankStatsModule {

    /**
     * Listener invoked once per frame. Every frame is folded into the singleton
     * [JankReporter]'s aggregation bucket (TEA-251) — no per-frame logging. The reporter
     * emits one `JankSnapshot` per segment (page/scroll boundary, background, threshold,
     * frozen frame) into the build-type `JankReport` sink (debug=logcat, release=no-op
     * seam for a later batched serverless upload).
     *
     * The passed `FrameData` is volatile (reused by JankStats); the reporter reads it
     * synchronously and never retains it.
     */
    @Provides
    fun providesOnFrameListener(jankReporter: JankReporter): JankStats.OnFrameListener =
        JankStats.OnFrameListener { frameData ->
            jankReporter.onFrame(frameData)
        }

    @Provides
    fun providesWindow(activity: Activity): Window = activity.window

    @Provides
    fun providesJankStats(
        window: Window,
        frameListener: JankStats.OnFrameListener,
    ): JankStats = JankStats.createAndTrack(window, frameListener)
}
