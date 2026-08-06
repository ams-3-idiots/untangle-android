package com.untangle.app

import android.app.Application
import com.untangle.core.analytics.environment.api.AnalyticsEnvironment
import dagger.hilt.android.HiltAndroidApp
import untangle.ai.kr.BuildConfig
import javax.inject.Inject

@HiltAndroidApp
class UntangleApplication : Application() {

    @Inject
    lateinit var analyticsEnvironment: AnalyticsEnvironment

    override fun onCreate() {
        // Hilt field injection lands inside super.onCreate() — analyticsEnvironment is not
        // usable before this line.
        super.onCreate()
        // Earliest app-owned hook in the process, so every later event carries the tag.
        // FirebaseInitProvider is a ContentProvider and has already run by now, so Firebase is
        // initialized; MainActivity.onCreate is strictly later and would race first_open.
        //
        // BuildConfig is generated in the `namespace` package (untangle.ai.kr), not this file's
        // package — hence the explicit import.
        analyticsEnvironment.start(BuildConfig.ANALYTICS_ENV)
    }
}
