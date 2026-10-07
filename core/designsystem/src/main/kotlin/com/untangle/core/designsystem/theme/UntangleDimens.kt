package com.untangle.core.designsystem.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** 시간 축(duration·easing)은 [UntangleMotion]이 소유한다. */
@Immutable
data class UntangleDimens(
    val space1: Dp = 4.dp,
    val space2: Dp = 8.dp,
    val space3: Dp = 12.dp,
    val space4: Dp = 16.dp,
    val space5: Dp = 20.dp,
    val space6: Dp = 24.dp,
    val space7: Dp = 28.dp,
    val space8: Dp = 32.dp,
    val space9: Dp = 36.dp,
    val space10: Dp = 40.dp,
    val space12: Dp = 48.dp,
    val space13: Dp = 52.dp,
    val space14: Dp = 56.dp,
    val space16: Dp = 64.dp,
    val gutter: Dp = 24.dp,
    /** `colors.border`와 짝. */
    val hairline: Dp = 1.dp,
    val cardElevation: Dp = 2.dp,
    val popElevation: Dp = 12.dp,
) {
    companion object {
        const val PRESS_SCALE_CONTROL = 0.95f

        const val PRESS_SCALE_CARD = 0.98f
    }
}

val LocalUntangleDimens = staticCompositionLocalOf { UntangleDimens() }
