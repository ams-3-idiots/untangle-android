package com.untangle.core.designsystem.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Spacing / elevation / motion tokens on a 4dp grid (DESIGN-SPEC(TEA-293) §4).
 * Read via `UntangleTheme.dimens`.
 */
@Immutable
data class UntangleDimens(
    // 4dp grid spacing scale
    val space1: Dp = 4.dp,
    val space2: Dp = 8.dp,
    val space3: Dp = 12.dp,
    val space4: Dp = 16.dp,
    val space5: Dp = 20.dp,
    val space6: Dp = 24.dp,
    val space7: Dp = 28.dp,
    /** section-margin: 태스크 그룹 간 수직 리듬. */
    val space8: Dp = 32.dp,
    /** Standard screen side padding. */
    val gutter: Dp = 20.dp,
    /** Hairline border thickness (paired with `colors.border`). */
    val hairline: Dp = 1.dp,
    /** Priority left accent stripe width on todo cards. */
    val accentStripe: Dp = 3.dp,
    // Elevations (soft warm shadows — see component shadow helpers)
    val cardElevation: Dp = 2.dp,
    val popElevation: Dp = 12.dp,
    val fabElevation: Dp = 10.dp,
    val sheetElevation: Dp = 16.dp,
    // Component sizing
    val checkCircle: Dp = 28.dp,
    val fabSize: Dp = 64.dp,
    val sendButton: Dp = 48.dp,
    val iconTile: Dp = 48.dp,
    val avatar: Dp = 24.dp,
    val handleWidth: Dp = 48.dp,
    val handleHeight: Dp = 6.dp,
    /** Linear progress bar track height — Etc/Progress 실측 8 (#97 재피닝, 구 6). */
    val progressTrack: Dp = 8.dp,
) {
    companion object {
        /** press-shrink scale for small controls (DESIGN-SPEC §1 motion). */
        const val PRESS_SCALE_CONTROL = 0.95f

        /** press-shrink scale for cards. */
        const val PRESS_SCALE_CARD = 0.98f
    }
}

val LocalUntangleDimens = staticCompositionLocalOf { UntangleDimens() }
