package com.untangle.core.analytics.replay.api

/**
 * 화면을 값이 아니라 **스택**으로 다룬다([enterScreen]/[exitScreen]) — 리플레이의 화면 이름은
 * 이벤트가 아니라 상태라, 오버레이(챗 시트)가 닫힐 때 아래 화면 이름으로 되돌리지 않으면 이후
 * 조작이 전부 오버레이에 귀속된다. 짝을 맞춰 부르는 곳은 core:ui `TrackScreenViewEvent`.
 */
interface SessionRecorder {
    /** 두 번째 호출부터는 무시된다 — Activity 재생성이 중복 초기화가 되지 않는다. */
    fun start()

    fun enterScreen(name: String)

    fun exitScreen(name: String)

    /** `AnalyticsHelper.setUserId`와 **같은 값** — 두 곳이 갈리면 조인 키가 사라진다. */
    fun setUserId(id: String?)
}
