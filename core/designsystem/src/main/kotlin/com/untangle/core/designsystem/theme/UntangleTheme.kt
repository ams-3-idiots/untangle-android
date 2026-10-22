package com.untangle.core.designsystem.theme

import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration

@Composable
fun UntangleTheme(
    content: @Composable () -> Unit,
) {
    val colors = UntangleLightColors
    val locales = LocalConfiguration.current.locales
    // APK 언어 리소스가 지원 언어뿐이라(app localeFilters) 플랫폼이 고른 언어가 0번에 온다.
    val typography = remember(locales) { UntangleDefaultTypography.forLanguage(locales[0].language) }
    val shapes = UntangleShapes()
    val dimens = UntangleDimens()
    CompositionLocalProvider(
        LocalUntangleColors provides colors,
        LocalUntangleTypography provides typography,
        LocalUntangleShapes provides shapes,
        LocalUntangleDimens provides dimens,
    ) {
        // bare MaterialTheme(스톡 기본값) — 브랜드 토큰은 전부 위 Local을 지나고, 이건 M3-native
        // 위젯이 해석할 테마가 있어야 해서만 존재한다. 안쪽 두 Local은 nearest-wins로 덮어쓴다.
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
