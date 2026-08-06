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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.untangle.core.designsystem.component.UntangleButton
import com.untangle.core.designsystem.component.UntangleButtonRole
import com.untangle.core.designsystem.component.UntangleButtonSize
import com.untangle.core.designsystem.component.UntangleButtonStyle
import com.untangle.core.designsystem.theme.UntangleTheme
import com.untangle.core.ui.R

/** 마스코트가 아니라 danger 아이콘서클을 쓰는 이유: 디자인에 "슬픈" 마스코트 변형이 없다. */
@Composable
fun UntangleErrorState(
    icon: ImageVector,
    title: String,
    description: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    retryLabel: String = stringResource(R.string.ui_error_state_retry),
    iconTint: Color = UntangleTheme.colors.priorityHigh.strong,
    iconBackground: Color = UntangleTheme.colors.background.darkgray,
    action: (@Composable () -> Unit)? = null,
) {
    StatusColumn(
        title = title,
        description = description,
        modifier = modifier,
        below = {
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
        },
        illustration = {
            StatusIconCircle(icon = icon, iconTint = iconTint, iconBackground = iconBackground)
        },
    )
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
