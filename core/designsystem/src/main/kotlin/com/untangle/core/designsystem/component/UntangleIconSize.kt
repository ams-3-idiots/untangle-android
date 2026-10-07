package com.untangle.core.designsystem.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.unit.Dp
import com.untangle.core.designsystem.theme.UntangleTheme

object UntangleIconSize {
    val small: Dp
        @Composable
        @ReadOnlyComposable
        get() = UntangleTheme.dimens.space4

    val medium: Dp
        @Composable
        @ReadOnlyComposable
        get() = UntangleTheme.dimens.space5

    val large: Dp
        @Composable
        @ReadOnlyComposable
        get() = UntangleTheme.dimens.space6
}
