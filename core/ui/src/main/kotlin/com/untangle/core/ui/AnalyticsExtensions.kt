package com.untangle.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.staticCompositionLocalOf
import com.untangle.core.analytics.AnalyticsHelper
import com.untangle.core.analytics.NoOpAnalyticsHelper
import com.untangle.core.analytics.NoOpSessionRecorder
import com.untangle.core.analytics.SessionRecorder

val LocalAnalyticsHelper = staticCompositionLocalOf<AnalyticsHelper> { NoOpAnalyticsHelper() }

val LocalSessionRecorder = staticCompositionLocalOf<SessionRecorder> { NoOpSessionRecorder() }

/**
 * 화면은 끊임없이 recompose 되므로 키 없는 로그 호출은 조회수를 무한정 부풀린다 — 키를 건
 * [DisposableEffect]가 요점이다. 리플레이 쪽은 화면 이름이 이벤트가 아니라 상태라, 뒤로 밀린
 * 화면(챗 오버레이가 닫힐 때)이 아래 화면에 이름을 돌려주도록 exit 반쪽도 필요하다.
 */
@Composable
fun TrackScreenViewEvent(
    screenName: String,
    screenClass: String? = null,
    analyticsHelper: AnalyticsHelper = LocalAnalyticsHelper.current,
    sessionRecorder: SessionRecorder = LocalSessionRecorder.current,
) = DisposableEffect(screenName, screenClass, analyticsHelper, sessionRecorder) {
    analyticsHelper.logScreenView(screenName, screenClass)
    sessionRecorder.enterScreen(screenName)
    onDispose { sessionRecorder.exitScreen(screenName) }
}

/**
 * 이름·파라미터는 Google 것이라 바꾸지 않는다 — 그대로 써야 내장 화면 리포트에 잡히고 iOS와도
 * BigQuery에서 한 컬럼으로 합쳐진다. wire 이름은 `screen_name`/`screen_class`이며, 이것들이
 * 착지하는 `firebase_screen*` 컬럼명을 클라이언트가 보내면 거부된다(reserved prefix, 기기 실측).
 */
fun AnalyticsHelper.logScreenView(screenName: String, screenClass: String? = null) {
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
