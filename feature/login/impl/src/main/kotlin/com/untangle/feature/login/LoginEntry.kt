package com.untangle.feature.login

import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.untangle.feature.login.api.LoginNavKey

/** 로그인을 마친 뒤 어느 탭으로 갈지는 app의 시작 탭 판정이 정한다. 판정 전에 로그인 화면을 걷으면 할 일 탭이 먼저 그려진다. */
fun EntryProviderScope<NavKey>.loginEntry(onLoginCompleted: () -> Unit) {
    entry<LoginNavKey> {
        LoginRoute(onLoginCompleted = onLoginCompleted)
    }
}
