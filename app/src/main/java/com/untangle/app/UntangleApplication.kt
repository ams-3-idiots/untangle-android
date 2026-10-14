package com.untangle.app

import android.app.Application
import com.untangle.core.analytics.attribution.api.AttributionTracker
import com.untangle.feature.chat.ChatHistoryWipe
import com.untangle.feature.login.OnboardingCompletion
import com.untangle.feature.notification.TaskReminders
import com.untangle.feature.notice.NoticeStorageWipe
import com.untangle.feature.widget.TodayTasksWidgetUpdates
import com.untangle.sync.TaskSync
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class UntangleApplication : Application() {

    @Inject
    lateinit var attributionTracker: AttributionTracker

    @Inject
    lateinit var taskReminders: TaskReminders

    @Inject
    lateinit var chatHistoryWipe: ChatHistoryWipe

    @Inject
    lateinit var noticeStorageWipe: NoticeStorageWipe

    @Inject
    lateinit var todayTasksWidgetUpdates: TodayTasksWidgetUpdates

    @Inject
    lateinit var taskSync: TaskSync

    @Inject
    lateinit var onboardingCompletion: OnboardingCompletion

    override fun onCreate() {
        super.onCreate()
        // SDK 계약상 메인 스레드의 Application.onCreate에서 가장 먼저 — AttributionTracker KDoc 참조.
        attributionTracker.start()
        // 조건 판정·조회는 전부 :notification 안에 있다 — 루트는 시작 시점만 정한다.
        taskReminders.start()
        chatHistoryWipe.start()
        noticeStorageWipe.start()
        todayTasksWidgetUpdates.start()
        // 실행 시점 판정과 계정 귀속은 전부 :sync 안에 있다 — 루트는 신호를 켜기만 한다.
        taskSync.start()
        onboardingCompletion.start()
    }
}
