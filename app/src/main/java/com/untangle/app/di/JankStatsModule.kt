package com.untangle.app.di

import android.app.Activity
import android.util.Log
import android.view.Window
import androidx.metrics.performance.JankStats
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
     * Listener invoked once per frame. We only act on janky frames; for now we log them
     * to logcat. A later production change can replace this body with a batched upload to
     * the serverless backend (gated behind debug/sampling).
     */
    @Provides
    fun providesOnFrameListener(): JankStats.OnFrameListener =
        JankStats.OnFrameListener { frameData ->
            if (frameData.isJank) {
                Log.v("UntangleJank", frameData.toString())
            }
        }

    @Provides
    fun providesWindow(activity: Activity): Window = activity.window

    @Provides
    fun providesJankStats(
        window: Window,
        frameListener: JankStats.OnFrameListener,
    ): JankStats = JankStats.createAndTrack(window, frameListener)
}
