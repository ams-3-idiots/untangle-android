package com.untangle.core.analytics

/**
 * 화면을 값이 아니라 **스택**으로 다룬다([enterScreen]/[exitScreen]) — 리플레이의 화면 이름은
 * 상태이고 바뀔 때마다 새 페이지가 시작되므로, 오버레이(챗 시트)가 닫힐 때 아래 화면으로 되돌리지
 * 않으면 이후 조작이 전부 오버레이에 귀속된다. core:ui `TrackScreenViewEvent`가 짝을 맞춰 부른다.
 */
interface SessionRecorder {
    /** 스타트업 Activity의 `onCreate`에서 한 번. 두 번째 호출부터는 무시된다. */
    fun start()

    fun enterScreen(name: String)

    fun exitScreen(name: String)

    /** [AnalyticsHelper.setUserId]와 **같은 값** — 리플레이 세션과 이벤트를 잇는 유일한 키다. */
    fun setUserId(id: String?)
}
