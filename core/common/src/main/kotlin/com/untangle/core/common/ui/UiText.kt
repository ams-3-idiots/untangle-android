package com.untangle.core.common.ui

import androidx.annotation.StringRes

/**
 * ViewModel·Repository가 만드는 사용자향 문구를 **해석하지 않은 채** 화면까지 실어 나르는 seam.
 * `Context.getString`은 Compose를 아는 쪽 소관이라 해석은 core:ui의 `UiText.asString()`이 한다.
 * 서버가 내려준 문장(RFC7807 `detail`)처럼 리소스가 없는 값은 [Raw]로 담는다.
 */
sealed interface UiText {

    /**
     * @property args `String.format` 인자. 배열이 아니라 `List`로 담아 [equals]가 값 비교가 되게 한다
     * (테스트가 이 동등성에 의존한다) — 생성은 [uiText] 팩토리가 편하다.
     */
    data class Res(@StringRes val id: Int, val args: List<Any> = emptyList()) : UiText

    data class Raw(val value: String) : UiText
}

/** `vararg`를 [UiText.Res]의 `List` 인자로 옮기는 팩토리. */
fun uiText(@StringRes id: Int, vararg args: Any): UiText.Res = UiText.Res(id, args.asList())
