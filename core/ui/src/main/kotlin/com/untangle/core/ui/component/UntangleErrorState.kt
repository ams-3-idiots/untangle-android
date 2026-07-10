package com.untangle.core.ui.component

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.tooling.preview.Preview
import com.untangle.core.designsystem.component.UntangleButton
import com.untangle.core.designsystem.component.UntangleButtonRole
import com.untangle.core.designsystem.component.UntangleButtonSize
import com.untangle.core.designsystem.component.UntangleButtonStyle
import com.untangle.core.designsystem.theme.UntangleTheme

/**
 * Full-content error state — the same centred [StatusColumn] as [UntangleEmptyState]
 * plus a retry button. Also serves the offline case: the caller supplies the offline
 * [icon] / copy / [onRetry] and it renders identically [#77]. Domain-free.
 *
 * @param icon the illustrative glyph shown inside the [iconBackground] circle.
 * @param title the primary line (`title2` / `ink`).
 * @param description the supporting line (`body3` / `label.neutral`).
 * @param onRetry invoked when the retry button is tapped.
 * @param retryLabel the retry button label; defaults to "다시 시도".
 * @param iconTint the glyph colour; defaults to `danger`.
 * @param iconBackground the circle tint; defaults to `background.darkgray`.
 * @param action optional extra content rendered below the retry button.
 */
@Composable
fun UntangleErrorState(
    icon: ImageVector,
    title: String,
    description: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    retryLabel: String = "다시 시도",
    iconTint: Color = UntangleTheme.colors.priorityHigh.strong,
    iconBackground: Color = UntangleTheme.colors.background.darkgray,
    action: (@Composable () -> Unit)? = null,
) {
    StatusColumn(
        icon = icon,
        title = title,
        description = description,
        iconTint = iconTint,
        iconBackground = iconBackground,
        modifier = modifier,
    ) {
        UntangleButton(
            text = retryLabel,
            onClick = onRetry,
            style = UntangleButtonStyle.Solid,
            role = UntangleButtonRole.Secondary,
            size = UntangleButtonSize.Medium,
        )
        action?.let {
            Spacer(Modifier.height(UntangleTheme.dimens.space4))
            it()
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun UntangleErrorStatePreview() {
    UntangleTheme {
        UntangleErrorState(
            icon = Icons.Filled.CloudOff,
            title = "연결이 불안정해요",
            description = "잠시 후 다시 시도해 주세요",
            onRetry = {},
            modifier = Modifier.fillMaxSize(),
        )
    }
}
