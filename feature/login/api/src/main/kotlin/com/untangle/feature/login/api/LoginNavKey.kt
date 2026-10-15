package com.untangle.feature.login.api

import androidx.navigation3.runtime.NavKey
import com.untangle.core.navigation.Navigator
import kotlinx.serialization.Serializable

@Serializable
data object LoginNavKey : NavKey

/** 로그인은 시작 전 화면이라 탭 스택과 오버레이를 모두 비운다. */
fun Navigator.navigateToLogin() = replaceAll(LoginNavKey)
