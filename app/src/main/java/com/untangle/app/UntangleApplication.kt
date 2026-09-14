package com.untangle.app

import android.app.Application
import com.untangle.feature.chat.ChatHistoryWipe
import com.untangle.feature.notification.TaskReminders
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class UntangleApplication : Application() {

    @Inject
    lateinit var taskReminders: TaskReminders

    @Inject
    lateinit var chatHistoryWipe: ChatHistoryWipe

    override fun onCreate() {
        super.onCreate()
        // 조건 판정·조회는 전부 :notification 안에 있다 — 루트는 시작 시점만 정한다.
        taskReminders.start()
        chatHistoryWipe.start()
    }
}
