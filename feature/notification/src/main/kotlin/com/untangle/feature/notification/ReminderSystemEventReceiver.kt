package com.untangle.feature.notification

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent

/**
 * 부팅은 예약을 지우고, 앱 업데이트는 지난 빌드가 건 예약을 남기며, 정확 알람 권한 변경은 예약을
 * 다른 호출로 다시 걸게 한다 — 셋 다 하는 일이 재동기화 하나라 수신자도 하나다.
 */
internal class ReminderSystemEventReceiver : BroadcastReceiver() {

    /**
     * 필드 주입(`@AndroidEntryPoint`)은 `super.onReceive()`가 주입을 수행하는데
     * `BroadcastReceiver.onReceive`는 abstract라 Kotlin이 그 호출을 컴파일하지 못한다.
     */
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    internal interface Deps {
        fun taskReminders(): TaskReminders
    }

    override fun onReceive(context: Context, intent: Intent) {
        val reminders = EntryPointAccessors
            .fromApplication(context.applicationContext, Deps::class.java)
            .taskReminders()
        val pending = goAsync()
        reminders.resyncAsync(onDone = pending::finish)
    }
}
