package com.untangle.core.designsystem.theme

import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable

/**
 * bare [MaterialTheme]은 M3-native 위젯(리플·ModalBottomSheet 골격)이 해석할 테마가 있어야
 * 해서 남긴다. 텍스트 스타일·선택 색은 그 **안쪽**에서 다시 제공해야 M3 기본값을 이긴다.
 */
@Composable
fun UntangleTheme(
    content: @Composable () -> Unit,
) {
    val colors = UntangleLightColors
    val typography = UntangleDefaultTypography
    val shapes = UntangleShapes()
    val dimens = UntangleDimens()
    CompositionLocalProvider(
        LocalUntangleColors provides colors,
        LocalUntangleTypography provides typography,
        LocalUntangleShapes provides shapes,
        LocalUntangleDimens provides dimens,
    ) {
        MaterialTheme {
            val selectionColors = TextSelectionColors(
                handleColor = colors.primary.normal,
                backgroundColor = colors.primary.normal.copy(alpha = 0.4f),
            )
            CompositionLocalProvider(LocalTextSelectionColors provides selectionColors) {
                ProvideTextStyle(value = typography.body1, content = content)
            }
        }
    }
}

object UntangleTheme {
    val colors: UntangleColors
        @Composable @ReadOnlyComposable get() = LocalUntangleColors.current

    val typography: UntangleTypography
        @Composable @ReadOnlyComposable get() = LocalUntangleTypography.current

    val shapes: UntangleShapes
        @Composable @ReadOnlyComposable get() = LocalUntangleShapes.current

    val dimens: UntangleDimens
        @Composable @ReadOnlyComposable get() = LocalUntangleDimens.current
}
