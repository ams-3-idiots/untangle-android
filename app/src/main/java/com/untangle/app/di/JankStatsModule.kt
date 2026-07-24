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
 * Activity-scoped wiring for JankStats. Installed in [ActivityComponent] because [JankStats]
 * tracks a single [Window], owned by the host Activity; injected as `dagger.Lazy<JankStats>`
 * and toggled with the Activity lifecycle (see MainActivity).
 */
@Module
@InstallIn(ActivityComponent::class)
object JankStatsModule {

    /**
     * Per-frame listener — every frame folds into the singleton [JankReporter]'s aggregation
     * bucket (no per-frame logging). The passed `FrameData` is volatile (reused by JankStats);
     * the reporter reads it synchronously and never retains it.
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
