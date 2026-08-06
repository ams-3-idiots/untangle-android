package com.untangle.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.staticCompositionLocalOf
import com.untangle.core.analytics.event.api.AnalyticsHelper
import com.untangle.core.analytics.replay.api.SessionRecorder

/** fallback이 없는 것이 의도다 — provider 누락이 신호 없는 영구 데이터 소실이 되면 안 된다. */
val LocalAnalyticsHelper = staticCompositionLocalOf<AnalyticsHelper> {
    error("LocalAnalyticsHelper not provided")
}

val LocalSessionRecorder = staticCompositionLocalOf<SessionRecorder> {
    error("LocalSessionRecorder not provided")
}

/**
 * 키가 붙은 [DisposableEffect]가 요지다 — 화면은 끊임없이 재구성되므로 키 없이 부르면 view 수가
 * 무한정 부풀어 오른다. [screenClass]를 넘기는 이유는 GA4 "페이지 및 화면" 리포트가 기본적으로
 * screen class 기준이라 미전달이면 전 화면이 한 행으로 합쳐지기 때문이다(SDK 자동 채움은 화면이
 * 아니라 Activity를 넣는데 이 앱엔 하나뿐이다).
 */
@Composable
fun TrackScreenViewEvent(
    screenName: String,
    screenClass: String = screenName,
    analyticsHelper: AnalyticsHelper = LocalAnalyticsHelper.current,
    sessionRecorder: SessionRecorder = LocalSessionRecorder.current,
) = DisposableEffect(screenName, screenClass, analyticsHelper, sessionRecorder) {
    analyticsHelper.logScreenView(screenName, screenClass)
    sessionRecorder.enterScreen(screenName)
    onDispose { sessionRecorder.exitScreen(screenName) }
}

/**
 * 이름·파라미터가 전부 Google 것이라 측정기준 등록 없이 기본 리포트에 들어가고, iOS도 같은 이름을
 * 보내 BigQuery에서 두 플랫폼이 한 컬럼으로 조인된다. wire 이름은 `screen_name`/`screen_class`고
 * 값이 안착하는 컬럼 `firebase_screen`은 SDK가 만든다 — 컬럼 이름을 클라이언트가 넘기면 예약
 * 접두사로 거부당한다(실기기 확인).
 */
fun AnalyticsHelper.logScreenView(screenName: String, screenClass: String = screenName) {
    logEvent(
        type = EVENT_SCREEN_VIEW,
        params = mapOf(
            PARAM_SCREEN_NAME to screenName,
            PARAM_SCREEN_CLASS to screenClass,
        ),
    )
}

private const val EVENT_SCREEN_VIEW = "screen_view"
private const val PARAM_SCREEN_NAME = "screen_name"
private const val PARAM_SCREEN_CLASS = "screen_class"
