package com.untangle.core.designsystem.theme

import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Motion tokens — duration/easing slots read via `UntangleTheme.motion`.
 *
 * 화면 전환·게이트·다이얼로그가 같은 템포를 쓰게 하는 단일 출처다. 이 계층이 없던 동안 화면
 * 전환은 Nav3 기본값(push/pop 700ms 크로스페이드 · 스와이프 back은 spring + 0.7 축소)에 맡겨져
 * **같은 pop인데 버튼과 제스처가 다르게** 보였고, 그 700ms는 앱이 손으로 쓰던 값들과도 무관했다.
 *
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
    /**
     * 표준 이징이 적용된 tween. 호출부가 `tween(motion.durationMedium)`을 직접 쓰면 이징을
     * 빠뜨려 화면마다 감속 곡선이 갈리므로, 값과 이징을 함께 내주는 이 헬퍼를 쓴다.
     */
    fun <T> spec(durationMillis: Int = durationMedium): TweenSpec<T> =
        tween(durationMillis = durationMillis, easing = easing)
}

val LocalUntangleMotion = staticCompositionLocalOf { UntangleMotion() }
