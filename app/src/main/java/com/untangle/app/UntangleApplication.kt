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
        // Hilt 필드 주입이 super.onCreate() 안에서 끝난다 — 이 줄보다 앞에서는 쓸 수 없다.
        super.onCreate()
        // 프로세스에서 app이 잡을 수 있는 가장 이른 지점이라 이후 모든 이벤트가 태그를 달고
        // 나간다(MainActivity.onCreate는 first_open과 경합한다).
        analyticsEnvironment.start(BuildConfig.ANALYTICS_ENV)
    }
}
