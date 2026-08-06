package com.untangle.core.common.ui

import androidx.annotation.StringRes

sealed interface UiText {

    // args 가 배열이면 equals 가 참조 비교로 무너진다 — SideEffect 를 값으로 비교하는 테스트가 깨진다.
    data class Res(@StringRes val id: Int, val args: List<Any> = emptyList()) : UiText

    data class Raw(val value: String) : UiText
}

fun uiText(@StringRes id: Int, vararg args: Any): UiText.Res = UiText.Res(id, args.asList())
