package com.untangle.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.untangle.core.designsystem.icon.UntangleIcons
import com.untangle.core.designsystem.theme.UntangleTheme

private val HeaderActionButtonSize = 44.dp
private val HeaderActionButtonIconSize = 24.dp

/**
 * 44 원형 흰 배경 헤더 액션 버튼 — [UntangleIconButton]을 쓰지 않는 이유: 그쪽은 글리프가 버튼 크기의
 * 절반(22)이고 그림자가 없으며, Circle 의 배경은 style 이 정한다. 그림자는 Figma 의 `0 6 24 rgba(26,26,36,0.1)`
 * 을 [Modifier.shadow] 고도로 근사한 값이다.
 */
@Composable
fun UntangleHeaderActionButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = UntangleTheme.colors
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(HeaderActionButtonSize)
            .pressScaleClickable(onClick = onClick)
            .shadow(
                elevation = UntangleTheme.dimens.popElevation,
                shape = CircleShape,
                ambientColor = colors.label.strong,
                spotColor = colors.label.strong,
            )
            .background(colors.background.basic, CircleShape),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = colors.label.strong,
            modifier = Modifier.size(HeaderActionButtonIconSize),
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun UntangleHeaderActionButtonPreview() {
    UntangleTheme {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(16.dp),
        ) {
            UntangleHeaderActionButton(
                icon = UntangleIcons.MeatballHorizontal,
                contentDescription = "메뉴",
                onClick = {},
            )
            UntangleHeaderActionButton(
                icon = UntangleIcons.Plus,
                contentDescription = "추가",
                onClick = {},
            )
        }
    }
}
