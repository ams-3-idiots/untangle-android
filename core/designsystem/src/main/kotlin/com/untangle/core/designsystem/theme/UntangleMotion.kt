package com.untangle.core.designsystem.theme

import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * 디자이너 정본이 없는 개발 판단값이라 `docs/design/designer-token-mapping-confirmation.md`에
 * 확인 항목으로 등재돼 있다.
 */
@Immutable
data class UntangleMotion(
    /** 한 요소가 나타났다 사라지는 정도 — 다이얼로그 등장, 접힘. */
    val durationFast: Int = 180,
    /** 화면 하나가 다른 화면으로 바뀌는 정도 — 백스택 push/pop, 게이트 교체. */
    val durationMedium: Int = 250,
    /** 값이 서서히 차오르는 정도 — 진행률 같은 상태 변화. */
    val durationSlow: Int = 320,
    val easing: Easing = FastOutSlowInEasing,
) {
    /** 호출부가 `tween(...)`을 직접 쓰면 이징을 빠뜨려 화면마다 감속 곡선이 갈린다. */
    fun <T> spec(durationMillis: Int = durationMedium): TweenSpec<T> =
        tween(durationMillis = durationMillis, easing = easing)
}

val LocalUntangleMotion = staticCompositionLocalOf { UntangleMotion() }
