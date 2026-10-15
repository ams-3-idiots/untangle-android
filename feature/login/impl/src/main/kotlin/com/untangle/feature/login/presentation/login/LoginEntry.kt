package com.untangle.feature.login.presentation.login

import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.untangle.core.navigation.Navigator
import com.untangle.feature.login.api.LoginRoute as LoginNavKey

/** 로그인은 언제나 탭 스택을 비운 채 열리므로, 시작 전 화면만 걷으면 시작 탭 루트가 보인다. */
fun EntryProviderScope<NavKey>.loginEntry(navigator: Navigator) {
    entry<LoginNavKey> {
        LoginRoute(onLoginCompleted = navigator::removePreStartRoutes)
    }
}
