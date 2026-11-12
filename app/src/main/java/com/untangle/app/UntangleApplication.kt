package com.untangle.app

import android.app.Application
import com.untangle.core.analytics.attribution.api.AttributionTracker
import com.untangle.core.auth.TokenManager
import com.untangle.feature.login.OnboardingCompletion
import com.untangle.feature.notification.EngagementReporter
import com.untangle.feature.notification.PushRegistration
import com.untangle.feature.notification.TaskReminders
import com.untangle.feature.widget.WidgetUpdates
import com.untangle.sync.CalendarSyncManager
import com.untangle.sync.TaskSync
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class UntangleApplication : Application() {

    @Inject
    lateinit var attributionTracker: AttributionTracker

    @Inject
    lateinit var tokenManager: TokenManager

    @Inject
    lateinit var taskReminders: TaskReminders

    @Inject
    lateinit var pushRegistration: PushRegistration

    @Inject
    lateinit var engagementReporter: EngagementReporter

    @Inject
    lateinit var widgetUpdates: WidgetUpdates

    @Inject
    lateinit var taskSync: TaskSync

    @Inject
    lateinit var calendarSyncManager: CalendarSyncManager

    @Inject
    lateinit var onboardingCompletion: OnboardingCompletion

    override fun onCreate() {
        super.onCreate()
        // SDK 계약상 메인 스레드의 Application.onCreate에서 가장 먼저 — AttributionTracker KDoc 참조.
        attributionTracker.start()
        tokenManager.start()
        // 조건 판정·조회는 전부 :notification 안에 있다 — 루트는 시작 시점만 정한다.
        taskReminders.start()
        sendPushTokenToServer()
        widgetUpdates.start()
        // 실행 시점 판정과 계정 귀속은 전부 :sync 안에 있다 — 루트는 신호를 켜기만 한다.
        taskSync.start()
        calendarSyncManager.start()
        onboardingCompletion.start()
    }

    private fun sendPushTokenToServer() {
        pushRegistration.start()
        engagementReporter.start()
    }
}
