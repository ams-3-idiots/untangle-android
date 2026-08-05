package com.untangle.app.di

import android.app.Activity
import android.view.Window
import androidx.metrics.performance.JankStats
import com.untangle.core.ui.jank.JankReporter
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.components.ActivityComponent

@Module
@InstallIn(ActivityComponent::class)
object JankStatsModule {

    /** The passed `FrameData` is reused by JankStats — read it synchronously, never retain it. */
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
