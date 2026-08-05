package com.untangle.core.analytics.replay.api

/**
 * 세션 리플레이 seam. `AnalyticsHelper`가 "무엇이 몇 번"을 세는 자리라면 이쪽은 "그 순간 화면에서
 * 무슨 일이"를 남긴다. 소비자는 백엔드를 모른다.
 *
 * 화면을 값이 아니라 **스택**으로 다루는 것([enterScreen]/[exitScreen])이 이 seam의 형태를
 * 결정한다: 리플레이의 화면 이름은 이벤트가 아니라 상태이고 바뀔 때마다 새 페이지가 시작되므로,
 * 오버레이(챗 시트)가 닫힐 때 아래 화면으로 되돌리지 않으면 이후 조작이 전부 오버레이에 귀속된다.
 * core:ui `TrackScreenViewEvent`가 진입·이탈 짝을 맞춰 부른다(core:ui `JankReporter`의 페이지
 * 스택과 같은 이유·같은 형상).
 */
interface SessionRecorder {
    /**
     * 스타트업 Activity의 `onCreate`에서 한 번. 두 번째 호출부터는 무시되므로 Activity 재생성이
     * 중복 초기화가 되지 않는다.
     */
    fun start()

    fun enterScreen(name: String)

    fun exitScreen(name: String)

    /**
     * `AnalyticsHelper.setUserId`와 **같은 값**을 받는다 — 리플레이 세션과 이벤트를 나중에 조인하는
     * 유일한 키라 두 곳이 갈리면 조인 자체가 성립하지 않는다.
     */
    fun setUserId(id: String?)
}
